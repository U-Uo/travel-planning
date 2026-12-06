package com.looptrip;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public final class PreferenceService {
    private static final Logger log = LoggerFactory.getLogger(PreferenceService.class);
    private static final List<String> LEARNABLE_FIELDS = List.of(
            "budget", "maxHotelPrice", "preferences", "maxRounds", "mustVisit");

    private final UserProfileFileRepository repository;
    private final PromotionPolicy promotionPolicy;
    private final PreferenceProperties properties;
    private final Clock clock;

    public PreferenceService(UserProfileFileRepository repository, PromotionPolicy promotionPolicy,
                             PreferenceProperties properties, Clock clock) {
        this.repository = repository;
        this.promotionPolicy = promotionPolicy;
        this.properties = properties;
        this.clock = clock;
    }

    public synchronized PreferenceLearningResult recordAcceptedRevision(String rawUserId, String sessionId,
                                                                         PlanningRequestDiff diff,
                                                                         PlanRequest revisedRequest) {
        String userId = UserProfileFileRepository.normalizeUserId(rawUserId);
        UserPreferenceData data = repository.load(userId);
        if (!data.learningEnabled() || diff == null || diff.changes().isEmpty()) {
            return new PreferenceLearningResult(List.of(), List.of());
        }
        Instant now = clock.instant();
        List<RevisionRecord> revisions = new ArrayList<>(data.revisions());
        List<ConfirmedPreference> confirmed = new ArrayList<>(data.confirmedPreferences());
        List<ConfirmedPreference> forgotten = new ArrayList<>();
        String condition = conditionOf(revisedRequest);

        for (Map.Entry<String, PlanningRequestDiff.Change> entry : diff.changes().entrySet()) {
            if (!LEARNABLE_FIELDS.contains(entry.getKey())) continue;
            RevisionRecord record = record(sessionId, entry.getKey(), entry.getValue(), condition, now);
            revisions.removeIf(existing -> existing.sessionId().equals(sessionId)
                    && existing.field().equals(entry.getKey()));
            revisions.add(record);
            List<ConfirmedPreference> opposites = confirmed.stream()
                    .filter(preference -> preference.field().equals(record.field()))
                    .filter(preference -> opposite(preference, record)).toList();
            confirmed.removeAll(opposites);
            forgotten.addAll(opposites);
        }

        List<PreferenceCandidate> candidates = recomputeCandidates(data.candidates(), revisions, now);
        List<PreferenceAuditEntry> audit = new ArrayList<>(data.auditLog());
        for (ConfirmedPreference removed : forgotten) {
            String reason = "用户在新会话中作出相反修改";
            audit.add(new PreferenceAuditEntry(now, "FORGOTTEN", removed.id(), reason));
            log.info("preference audit userId={} action=FORGOTTEN preferenceId={} reason={}",
                    userId, removed.id(), reason);
        }
        repository.save(new UserPreferenceData(userId, true, revisions, candidates, confirmed, audit));
        return new PreferenceLearningResult(candidates.stream()
                .filter(candidate -> candidate.state() == PreferencePromotionState.CONFIRM_REQUIRED
                        || candidate.state() == PreferencePromotionState.CONDITIONAL_CONFIRM_REQUIRED)
                .filter(candidate -> data.candidates().stream()
                        .filter(previous -> previous.id().equals(candidate.id()))
                        .noneMatch(previous -> previous.state() == PreferencePromotionState.CONFIRM_REQUIRED
                                || previous.state() == PreferencePromotionState.CONDITIONAL_CONFIRM_REQUIRED))
                .toList(), forgotten);
    }

    public synchronized PreferenceConfirmationResult confirm(String rawUserId, String candidateId,
                                                              boolean remember) {
        UserPreferenceData data = repository.load(rawUserId);
        PreferenceCandidate candidate = data.candidates().stream()
                .filter(item -> item.id().equals(candidateId)).findFirst().orElse(null);
        if (candidate == null) return new PreferenceConfirmationResult(false, "偏好候选不存在", null, null);
        if (candidate.state() != PreferencePromotionState.CONFIRM_REQUIRED
                && candidate.state() != PreferencePromotionState.CONDITIONAL_CONFIRM_REQUIRED) {
            return new PreferenceConfirmationResult(false, "该候选尚未达到确认条件", candidate, null);
        }
        List<PreferenceCandidate> candidates = new ArrayList<>(data.candidates());
        candidates.remove(candidate);
        if (!remember) {
            repository.save(new UserPreferenceData(data.userId(), data.learningEnabled(), data.revisions(),
                    candidates, data.confirmedPreferences(), data.auditLog()));
            return new PreferenceConfirmationResult(true, "已忽略该偏好候选", candidate, null);
        }
        Instant now = clock.instant();
        ConfirmedPreference preference = new ConfirmedPreference(UUID.randomUUID().toString(), candidate.field(),
                candidate.content(), candidate.direction(), 1d, candidate.condition(), candidate.learnedAt(),
                now, now, null, candidate.sourceSessionIds());
        List<ConfirmedPreference> confirmed = new ArrayList<>(data.confirmedPreferences());
        confirmed.removeIf(item -> item.field().equals(candidate.field())
                && Objects.equals(item.condition(), candidate.condition()));
        confirmed.add(preference);
        List<PreferenceAuditEntry> audit = new ArrayList<>(data.auditLog());
        audit.add(new PreferenceAuditEntry(now, "CONFIRMED", preference.id(), "用户明确确认保存"));
        repository.save(new UserPreferenceData(data.userId(), data.learningEnabled(), data.revisions(), candidates,
                confirmed, audit));
        return new PreferenceConfirmationResult(true, "偏好已记住", candidate, preference);
    }

    public synchronized UserProfile recall(String rawUserId, PlanRequest request) {
        return recallWithEvents(rawUserId, request).profile();
    }

    public synchronized ProfileRecall recallWithEvents(String rawUserId, PlanRequest request) {
        UserPreferenceData beforeDecay = repository.load(rawUserId);
        UserPreferenceData data = decay(beforeDecay);
        List<ConfirmedPreference> forgottenOrDecayed = beforeDecay.confirmedPreferences().stream()
                .filter(old -> data.confirmedPreferences().stream().noneMatch(now -> now.id().equals(old.id()))
                        || data.confirmedPreferences().stream().anyMatch(now -> now.id().equals(old.id())
                        && Double.compare(now.confidence(), old.confidence()) != 0))
                .toList();
        Instant now = clock.instant();
        List<ConfirmedPreference> selected = data.confirmedPreferences().stream()
                .filter(item -> conditionMatches(item.condition(), request))
                .filter(item -> !explicitlyOverrides(item, request))
                .sorted(Comparator.comparingInt((ConfirmedPreference item) -> relevance(item.field(), request)).reversed()
                        .thenComparing(item -> item.condition().isBlank() ? 1 : 0)
                        .thenComparing(ConfirmedPreference::confidence, Comparator.reverseOrder())
                        .thenComparing(ConfirmedPreference::lastUsedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(properties.getMaxRecall()).toList();
        if (!selected.isEmpty()) {
            List<ConfirmedPreference> updated = data.confirmedPreferences().stream()
                    .map(item -> selected.stream().anyMatch(chosen -> chosen.id().equals(item.id()))
                            ? item.usedAt(now) : item).toList();
            repository.save(new UserPreferenceData(data.userId(), data.learningEnabled(), data.revisions(),
                    data.candidates(), updated, data.auditLog()));
        }
        UserProfile profile = new UserProfile(selected.stream().map(item -> new Preference(
                item.condition().isBlank() ? item.field() : item.field() + "（条件：" + item.condition() + "）",
                item.content())).toList());
        return new ProfileRecall(profile, forgottenOrDecayed);
    }

    public synchronized UserPreferenceData export(String userId) { return repository.load(userId); }

    public synchronized boolean deletePreference(String userId, String preferenceId) {
        UserPreferenceData data = repository.load(userId);
        ConfirmedPreference target = data.confirmedPreferences().stream()
                .filter(item -> item.id().equals(preferenceId)).findFirst().orElse(null);
        if (target == null) return false;
        List<ConfirmedPreference> confirmed = new ArrayList<>(data.confirmedPreferences());
        confirmed.remove(target);
        List<PreferenceAuditEntry> audit = new ArrayList<>(data.auditLog());
        audit.add(new PreferenceAuditEntry(clock.instant(), "FORGOTTEN", target.id(), "用户删除单条偏好"));
        repository.save(new UserPreferenceData(data.userId(), data.learningEnabled(), data.revisions(),
                data.candidates(), confirmed, audit));
        log.info("preference audit userId={} action=FORGOTTEN preferenceId={} reason=user-delete",
                data.userId(), target.id());
        return true;
    }

    public synchronized void clear(String userId) {
        UserPreferenceData data = repository.load(userId);
        Instant now = clock.instant();
        List<PreferenceAuditEntry> audit = new ArrayList<>(data.auditLog());
        data.confirmedPreferences().forEach(item -> audit.add(
                new PreferenceAuditEntry(now, "FORGOTTEN", item.id(), "用户清空画像")));
        repository.save(new UserPreferenceData(data.userId(), data.learningEnabled(), List.of(), List.of(),
                List.of(), audit));
        log.info("preference audit userId={} action=FORGOTTEN reason=user-clear count={}",
                data.userId(), data.confirmedPreferences().size());
    }

    public synchronized UserPreferenceData setLearningEnabled(String userId, boolean enabled) {
        UserPreferenceData data = repository.load(userId);
        UserPreferenceData updated = new UserPreferenceData(data.userId(), enabled, data.revisions(),
                data.candidates(), data.confirmedPreferences(), data.auditLog());
        repository.save(updated);
        return updated;
    }

    private UserPreferenceData decay(UserPreferenceData data) {
        Instant now = clock.instant();
        List<ConfirmedPreference> kept = new ArrayList<>();
        List<PreferenceAuditEntry> audit = new ArrayList<>(data.auditLog());
        boolean changed = false;
        for (ConfirmedPreference item : data.confirmedPreferences()) {
            Instant base = item.lastDecayedAt() == null ? item.lastUsedAt() : item.lastDecayedAt();
            if (base == null) base = item.confirmedAt();
            if (base != null && !base.plus(properties.getDecayAfter()).isAfter(now)) {
                double confidence = item.confidence() * properties.getDecayFactor();
                changed = true;
                if (confidence < properties.getDeleteThreshold()) {
                    audit.add(new PreferenceAuditEntry(now, "FORGOTTEN", item.id(), "长期未使用且置信度低于阈值"));
                    log.info("preference audit userId={} action=FORGOTTEN preferenceId={} reason=decay-delete",
                            data.userId(), item.id());
                } else {
                    kept.add(item.decayed(confidence, now));
                    audit.add(new PreferenceAuditEntry(now, "DECAYED", item.id(), "超过未使用期限，降低置信度"));
                    log.info("preference audit userId={} action=DECAYED preferenceId={} confidence={}",
                            data.userId(), item.id(), confidence);
                }
            } else kept.add(item);
        }
        if (!changed) return data;
        UserPreferenceData updated = new UserPreferenceData(data.userId(), data.learningEnabled(), data.revisions(),
                data.candidates(), kept, audit);
        repository.save(updated);
        return updated;
    }

    private List<PreferenceCandidate> recomputeCandidates(List<PreferenceCandidate> old,
                                                          List<RevisionRecord> records, Instant now) {
        Map<String, List<RevisionRecord>> byField = records.stream()
                .collect(Collectors.groupingBy(RevisionRecord::field));
        List<PreferenceCandidate> result = new ArrayList<>();
        for (Map.Entry<String, List<RevisionRecord>> entry : byField.entrySet()) {
            List<RevisionRecord> observations = entry.getValue().stream()
                    .sorted(Comparator.comparing(RevisionRecord::observedAt)).toList();
            PromotionDecision decision = promotionPolicy.evaluate(observations);
            RevisionRecord latest = observations.get(observations.size() - 1);
            PreferenceCandidate previous = old.stream().filter(item -> item.field().equals(entry.getKey()))
                    .findFirst().orElse(null);
            List<String> sessions = observations.stream().map(RevisionRecord::sessionId)
                    .collect(Collectors.collectingAndThen(Collectors.toCollection(LinkedHashSet::new), List::copyOf));
            result.add(new PreferenceCandidate(previous == null ? UUID.randomUUID().toString() : previous.id(),
                    entry.getKey(), content(latest), latest.direction(), latest.condition(), decision.state(),
                    decision.reason(), sessions, previous == null ? now : previous.learnedAt(), now));
        }
        return List.copyOf(result);
    }

    private RevisionRecord record(String sessionId, String field, PlanningRequestDiff.Change change,
                                  String condition, Instant now) {
        String before = stringify(change.before());
        String after = stringify(change.after());
        return new RevisionRecord(UUID.randomUUID().toString(), sessionId, field, before, after,
                direction(field, before, after), condition, now);
    }

    private String direction(String field, String before, String after) {
        if (List.of("budget", "maxHotelPrice", "maxRounds").contains(field)) {
            try {
                int compared = new BigDecimal(after).compareTo(new BigDecimal(before));
                return compared > 0 ? "INCREASE" : compared < 0 ? "DECREASE" : "UNCHANGED";
            } catch (NumberFormatException ignored) { return "SET"; }
        }
        if ("mustVisit".equals(field)) return "ADD";
        return "SET:" + after.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private String content(RevisionRecord record) {
        return switch (record.field()) {
            case "budget" -> "总预算调整为 " + record.afterValue() + " 元";
            case "maxHotelPrice" -> "酒店每晚限价调整为 " + record.afterValue() + " 元";
            case "maxRounds" -> "最多规划轮次调整为 " + record.afterValue();
            case "mustVisit" -> "必去景点包含 " + record.afterValue();
            default -> record.afterValue();
        };
    }

    private boolean opposite(ConfirmedPreference preference, RevisionRecord record) {
        if (("INCREASE".equals(preference.direction()) && "DECREASE".equals(record.direction()))
                || ("DECREASE".equals(preference.direction()) && "INCREASE".equals(record.direction()))) return true;
        if (!"preferences".equals(record.field())) return false;
        String oldValue = preference.content().replace("不", "");
        String newValue = record.afterValue().replace("不", "");
        if (oldValue.equals(newValue) && preference.content().contains("不") != record.afterValue().contains("不"))
            return true;
        return oppositePair(preference.content(), record.afterValue(), "安静", "热闹")
                || oppositePair(preference.content(), record.afterValue(), "紧凑", "宽松")
                || oppositePair(preference.content(), record.afterValue(), "酒店", "民宿");
    }

    private boolean oppositePair(String left, String right, String a, String b) {
        return (left.contains(a) && right.contains(b)) || (left.contains(b) && right.contains(a));
    }

    private String conditionOf(PlanRequest request) {
        String value = request == null || request.preferences() == null ? "" : request.preferences();
        if (value.contains("带孩子") || value.contains("亲子") || value.contains("儿童")) return "带孩子";
        if (value.contains("带老人") || value.contains("老人")) return "带老人";
        if (value.contains("商务")) return "商务出行";
        return "";
    }

    private boolean conditionMatches(String condition, PlanRequest request) {
        if (condition == null || condition.isBlank()) return true;
        return condition.equals(conditionOf(request));
    }

    private boolean explicitlyOverrides(ConfirmedPreference item, PlanRequest request) {
        if (request == null) return false;
        return switch (item.field()) {
            case "preferences" -> preferenceConflict(item.content(), request.preferences());
            case "mustVisit" -> !request.mustVisit().isEmpty();
            case "budget" -> differs(item.content(), request.budget());
            case "maxHotelPrice" -> differs(item.content(), request.maxNightlyPrice());
            case "maxRounds" -> differs(item.content(), BigDecimal.valueOf(request.maxRounds()));
            default -> false;
        };
    }

    private boolean preferenceConflict(String learned, String explicit) {
        if (explicit == null || explicit.isBlank()) return false;
        return oppositePair(learned, explicit, "民宿", "酒店")
                || oppositePair(learned, explicit, "爬山", "不爬山")
                || oppositePair(learned, explicit, "安静", "热闹")
                || oppositePair(learned, explicit, "紧凑", "宽松")
                || oppositePair(learned, explicit, "早起", "睡懒觉");
    }

    private boolean differs(String content, BigDecimal explicitValue) {
        if (explicitValue == null) return false;
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("-?\\d+(?:\\.\\d+)?").matcher(content);
        if (!matcher.find()) return false;
        return new BigDecimal(matcher.group()).compareTo(explicitValue) != 0;
    }

    private int relevance(String field, PlanRequest request) {
        if ("preferences".equals(field)) return 5;
        if ("mustVisit".equals(field)) return 4;
        if ("maxHotelPrice".equals(field)) return 3;
        if ("budget".equals(field)) return 2;
        return 1;
    }

    private String stringify(Object value) {
        if (value instanceof List<?> list) return list.stream().map(String::valueOf).collect(Collectors.joining("、"));
        return String.valueOf(value);
    }
}
