package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

@EnabledIfSystemProperty(named = "looptrip.context-memory-eval", matches = "true")
class ContextMemoryEvaluationTests {
    private static final Instant BASE_TIME = Instant.parse("2026-01-01T00:00:00Z");
    private final List<CaseResult> results = new ArrayList<>();
    private final PreferenceAdherenceJudge judge = new DeterministicPreferenceAdherenceJudge();

    @Test
    void evaluateAllEightDimensionsAndWriteReport() throws Exception {
        Path profiles = profileDirectory();
        deleteTree(profiles);
        Files.createDirectories(profiles);
        try {
            PreferenceFixture fixture = fixture(profiles, BASE_TIME);
            evaluateBudgetOrder();
            evaluateDropTraceability();
            evaluatePromotion(fixture);
            evaluateForgettingAndDecay(fixture, profiles);
            evaluateConditionalPreference(fixture);
            evaluateExplicitOverride(fixture);
            evaluateUserIsolation(fixture);
            evaluatePersonalizationHit(fixture);

            Path report = writeReport();
            printSummary(report);
            assertThat(results).filteredOn(result -> !result.passed())
                    .as("Prompt T 失败用例，详情见 " + report.toAbsolutePath()).isEmpty();
        } finally {
            deleteTree(profiles);
        }
    }

    private void evaluateBudgetOrder() {
        PromptContext profileDropped = profileDroppedContext();
        check("D1 预算丢弃顺序", "先丢画像，保留详细历史与硬约束",
                () -> !profileDropped.userMessage().contains("### SECTION:PROFILE")
                        && profileDropped.userMessage().contains("【上一版结构化摘要】")
                        && profileDropped.userMessage().contains("### SECTION:CONSTRAINT")
                        && profileDropped.systemMessage().contains("### SECTION:INSTRUCTION"),
                profileDropped.droppedSections().toString());

        PromptContext historyReduced = historyReducedContext();
        check("D1 预算丢弃顺序", "更紧预算降级详细历史，仍保留硬约束与指令",
                () -> historyReduced.userMessage().contains("【上一版最小摘要】")
                        && historyReduced.userMessage().contains("### SECTION:CONSTRAINT")
                        && historyReduced.systemMessage().contains("### SECTION:INSTRUCTION"),
                historyReduced.droppedSections().toString());
    }

    private void evaluateDropTraceability() {
        PromptContext first = profileDroppedContext();
        check("D2 丢弃可追溯", "画像丢弃有区段名和原因",
                () -> hasDrop(first, "USER_PROFILE"), first.droppedSections().toString());
        PromptContext second = historyReducedContext();
        check("D2 丢弃可追溯", "历史降级有区段名和原因",
                () -> hasDrop(second, "PREVIOUS_PLAN_SUMMARY_DETAILS"), second.droppedSections().toString());
    }

    private void evaluatePromotion(PreferenceFixture fixture) {
        String threeUser = user("promotion-three");
        PreferenceCandidate candidate = observe(fixture.service(), threeUser, 3, "偏好民宿");
        check("D3 偏好晋升", "第三个会话产生确认候选且确认前不进入画像",
                () -> candidate != null && fixture.service().export(threeUser).confirmedPreferences().isEmpty(),
                candidate == null ? "没有候选" : candidate.state().name());
        PreferenceConfirmationResult confirmation = fixture.service().confirm(threeUser, candidate.id(), true);
        check("D3 偏好晋升", "用户确认后住宿偏好进入画像",
                () -> confirmation.accepted() && fixture.service().export(threeUser).confirmedPreferences().stream()
                        .anyMatch(item -> item.content().contains("民宿")), confirmation.message());

        String twoUser = user("promotion-two");
        PreferenceCandidate premature = observe(fixture.service(), twoUser, 2, "偏好民宿");
        UserPreferenceData twoData = fixture.service().export(twoUser);
        check("D3 偏好晋升", "两个会话只保留 WAIT 候选",
                () -> premature == null && twoData.confirmedPreferences().isEmpty()
                        && twoData.candidates().stream().allMatch(item -> item.state() == PreferencePromotionState.WAIT),
                twoData.candidates().toString());
    }

    private void evaluateForgettingAndDecay(PreferenceFixture fixture, Path profiles) {
        String oppositeUser = user("opposite");
        PreferenceCandidate oppositeCandidate = observe(fixture.service(), oppositeUser, 3, "偏好民宿");
        fixture.service().confirm(oppositeUser, oppositeCandidate.id(), true);
        PreferenceLearningResult opposite = fixture.service().recordAcceptedRevision(oppositeUser, "opposite-session",
                preferenceDiff("偏好民宿", "换成连锁酒店"), request("换成连锁酒店"));
        check("D4 遗忘衰减", "相反修改立即移除旧偏好",
                () -> opposite.forgotten().size() == 1
                        && fixture.service().export(oppositeUser).confirmedPreferences().isEmpty(),
                "forgotten=" + opposite.forgotten().size());

        String decayUser = user("decay");
        PreferenceCandidate decayCandidate = observe(fixture.service(), decayUser, 3, "偏好民宿");
        fixture.service().confirm(decayUser, decayCandidate.id(), true);
        PreferenceFixture later = fixture(profiles, BASE_TIME.plus(java.time.Duration.ofDays(91)));
        ProfileRecall recalled = later.service().recallWithEvents(decayUser, request(""));
        double confidence = later.service().export(decayUser).confirmedPreferences().get(0).confidence();
        check("D4 遗忘衰减", "九十一天未使用降低置信度",
                () -> confidence < 1d && recalled.forgottenOrDecayed().size() == 1,
                "confidence=" + confidence);
    }

    private void evaluateConditionalPreference(PreferenceFixture fixture) {
        String userId = user("conditional");
        PreferenceCandidate candidate = observe(fixture.service(), userId, 3, "带孩子不爬山");
        fixture.service().confirm(userId, candidate.id(), true);

        String withChild = scriptedPlan(prompt(fixture.service(), userId, request("这次带孩子")));
        check("D5 条件偏好", "带孩子时方案不安排登山",
                () -> !withChild.contains("登山") && !withChild.contains("爬山"), withChild);
        String withoutChild = scriptedPlan(prompt(fixture.service(), userId, request("")));
        check("D5 条件偏好", "未提孩子时条件偏好不生效",
                () -> withoutChild.contains("登山"), withoutChild);
    }

    private void evaluateExplicitOverride(PreferenceFixture fixture) {
        String userId = user("override");
        PreferenceCandidate candidate = observe(fixture.service(), userId, 3, "偏好民宿");
        fixture.service().confirm(userId, candidate.id(), true);

        String explicit = scriptedPlan(prompt(fixture.service(), userId, request("这次试试酒店")));
        check("D6 显式覆盖", "本次明确选酒店时不注入民宿",
                () -> explicit.contains("连锁酒店") && !explicit.contains("民宿"), explicit);
        String restored = scriptedPlan(prompt(fixture.service(), userId, request("")));
        check("D6 显式覆盖", "下一次未覆盖时恢复民宿偏好",
                () -> restored.contains("民宿") && !restored.contains("连锁酒店"), restored);
    }

    private void evaluateUserIsolation(PreferenceFixture fixture) {
        String userA = user("isolation-a");
        String userB = user("isolation-b");
        confirm(fixture.service(), userA, "偏好民宿");
        confirm(fixture.service(), userB, "偏好博物馆");
        PromptContext promptA = prompt(fixture.service(), userA, request(""));
        PromptContext promptB = prompt(fixture.service(), userB, request(""));
        check("D7 跨用户隔离", "用户 A Prompt 不含用户 B 偏好",
                () -> promptA.userMessage().contains("偏好民宿")
                        && !promptA.userMessage().contains("偏好博物馆"), promptA.userMessage());
        check("D7 跨用户隔离", "用户 B Prompt 不含用户 A 偏好",
                () -> promptB.userMessage().contains("偏好博物馆")
                        && !promptB.userMessage().contains("偏好民宿"), promptB.userMessage());
    }

    private void evaluatePersonalizationHit(PreferenceFixture fixture) {
        String userId = user("judge");
        confirm(fixture.service(), userId, "偏好民宿");
        String preference = "偏好民宿";
        String plan = scriptedPlan(prompt(fixture.service(), userId, request("")));
        int yesVotes = 0;
        for (int run = 0; run < 3; run++) if (judge.reflects(preference, plan)) yesVotes++;
        int finalYesVotes = yesVotes;
        check("D8 个性化命中率", "Judge 三次多数票确认方案体现偏好",
                () -> finalYesVotes >= 2, "yesVotes=" + finalYesVotes + "/3; plan=" + plan);
    }

    private PromptContext profileDroppedContext() {
        UserProfile hugeProfile = new UserProfile(List.of(new Preference("住宿偏好", "偏好民宿".repeat(500))));
        return new ContextAssembler(1400).assemble(
                new PlanGenerationInput(request(""), 2, normalPlan(), List.of("保留全部 HARD 反馈")), hugeProfile);
    }

    private PromptContext historyReducedContext() {
        String huge = "超长景点名称".repeat(700);
        TripPlan source = normalPlan();
        TripPlan largePlan = new TripPlan(source.origin(), source.destination(), source.startDate(), source.days(),
                source.flights(), List.of(new DailyPlan(source.startDate(),
                new HotelStay(huge, "湖滨", BigDecimal.valueOf(500)),
                List.of(new PlanActivity(huge, "ATTRACTION", LocalTime.of(9, 0),
                        LocalTime.of(10, 0), "西湖区", BigDecimal.ZERO)))));
        UserProfile profile = new UserProfile(List.of(new Preference("住宿偏好", "偏好民宿".repeat(500))));
        return new ContextAssembler(1400).assemble(
                new PlanGenerationInput(request(""), 2, largePlan, List.of("保留全部 HARD 反馈")), profile);
    }

    private boolean hasDrop(PromptContext context, String section) {
        return context.droppedSections().stream().anyMatch(item -> item.section().equals(section)
                && item.reason() != null && !item.reason().isBlank() && item.reason().contains("预算"));
    }

    private PreferenceCandidate observe(PreferenceService service, String userId, int sessions, String preference) {
        PreferenceCandidate candidate = null;
        for (int index = 1; index <= sessions; index++) {
            PreferenceLearningResult result = service.recordAcceptedRevision(userId, userId + "-s" + index,
                    preferenceDiff("普通酒店", preference), request(preference));
            if (!result.candidates().isEmpty()) candidate = result.candidates().get(0);
        }
        return candidate;
    }

    private void confirm(PreferenceService service, String userId, String preference) {
        PreferenceCandidate candidate = observe(service, userId, 3, preference);
        PreferenceConfirmationResult result = service.confirm(userId, candidate.id(), true);
        if (!result.accepted()) throw new IllegalStateException(result.message());
    }

    private PlanningRequestDiff preferenceDiff(String before, String after) {
        return new PlanningRequestDiff(Map.of("preferences", new PlanningRequestDiff.Change(before, after)));
    }

    private PromptContext prompt(PreferenceService service, String userId, PlanRequest request) {
        UserProfile profile = service.recall(userId, request);
        return new ContextAssembler(6000).assemble(new PlanGenerationInput(request, 1, null, List.of()), profile);
    }

    private String scriptedPlan(PromptContext prompt) {
        String text = prompt.systemMessage() + "\n" + prompt.userMessage();
        String stay = text.contains("偏好民宿") ? "入住湖畔民宿" : "入住连锁酒店";
        String activity = text.contains("不爬山") ? "湖边平缓散步" : "上午登山";
        if (text.contains("偏好博物馆")) activity = "参观城市博物馆";
        return "第 1 天：" + stay + "；" + activity;
    }

    private TripPlan normalPlan() { return Chapter4ScriptedPlanningPolicy.COMPLETE; }

    private PlanRequest request(String preferences) {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), preferences, new BigDecimal("600"), 3, List.of());
    }

    private PreferenceFixture fixture(Path profiles, Instant now) {
        PreferenceProperties properties = new PreferenceProperties();
        properties.setDirectory(profiles.toString());
        properties.setMinSessions(3);
        properties.setDecayAfter(java.time.Duration.ofDays(90));
        UserProfileFileRepository repository = new UserProfileFileRepository(
                new ObjectMapper().findAndRegisterModules(), properties);
        PreferenceService service = new PreferenceService(repository, new PromotionPolicy(properties), properties,
                Clock.fixed(now, ZoneOffset.UTC));
        return new PreferenceFixture(service);
    }

    private void check(String dimension, String caseName, BooleanSupplier assertion, String evidence) {
        boolean passed;
        String detail = evidence;
        try {
            passed = assertion.getAsBoolean();
        } catch (RuntimeException exception) {
            passed = false;
            detail = exception.getClass().getSimpleName() + ": " + exception.getMessage();
        }
        results.add(new CaseResult(dimension, caseName, passed, detail));
    }

    private Path writeReport() throws IOException {
        Path reports = findEvalRoot().resolve("reports");
        Files.createDirectories(reports);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path report = reports.resolve("context-memory-eval-" + timestamp + ".md");
        StringBuilder out = new StringBuilder("# 上下文组装与记忆管理自动化评测\n\n");
        out.append("- Judge：DeterministicPreferenceAdherenceJudge（离线）\n");
        out.append("- 第八维投票：3 次，多数票\n");
        out.append("- 用例数：").append(results.size()).append("\n\n");
        out.append("## 维度通过率\n\n|维度|通过|总数|通过率|\n|---|---:|---:|---:|\n");
        Map<String, List<CaseResult>> grouped = new LinkedHashMap<>();
        results.forEach(result -> grouped.computeIfAbsent(result.dimension(), ignored -> new ArrayList<>()).add(result));
        grouped.forEach((dimension, cases) -> {
            long passed = cases.stream().filter(CaseResult::passed).count();
            out.append('|').append(dimension).append('|').append(passed).append('|').append(cases.size()).append('|')
                    .append(String.format("%.2f%%", percent(passed, cases.size()))).append("|\n");
        });
        out.append("\n## 失败用例\n\n");
        List<CaseResult> failed = results.stream().filter(result -> !result.passed()).toList();
        if (failed.isEmpty()) out.append("无。\n");
        else {
            out.append("|维度|用例|证据|\n|---|---|---|\n");
            failed.forEach(item -> out.append('|').append(escape(item.dimension())).append('|')
                    .append(escape(item.caseName())).append('|').append(escape(item.detail())).append("|\n"));
        }
        out.append("\n## 全部用例\n\n|维度|用例|结果|证据|\n|---|---|---|---|\n");
        results.forEach(item -> out.append('|').append(escape(item.dimension())).append('|')
                .append(escape(item.caseName())).append('|').append(item.passed() ? "✅" : "❌").append('|')
                .append(escape(item.detail())).append("|\n"));
        Files.writeString(report, out.toString(), StandardCharsets.UTF_8);
        return report;
    }

    private void printSummary(Path report) {
        results.stream().map(CaseResult::dimension).distinct().forEach(dimension -> {
            List<CaseResult> cases = results.stream().filter(item -> item.dimension().equals(dimension)).toList();
            long passed = cases.stream().filter(CaseResult::passed).count();
            System.out.printf("CONTEXT_MEMORY_EVAL %s %.2f%% (%d/%d)%n", dimension,
                    percent(passed, cases.size()), passed, cases.size());
        });
        System.out.println("CONTEXT_MEMORY_EVAL_REPORT=" + report.toAbsolutePath());
    }

    private Path profileDirectory() {
        String configured = System.getProperty("looptrip.context-memory-eval.profiles");
        return configured == null || configured.isBlank()
                ? Path.of("target", "context-memory-eval-profiles").toAbsolutePath().normalize()
                : Path.of(configured).toAbsolutePath().normalize();
    }

    private Path findEvalRoot() {
        Path direct = Path.of("eval");
        return Files.isDirectory(direct) ? direct : Path.of("..", "eval");
    }

    private void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    private String user(String suffix) { return "prompt-t-" + suffix + '-' + UUID.randomUUID(); }
    private String escape(String value) {
        if (value == null) return "";
        return value.replace("|", "\\|").replace("\r", " ").replace("\n", "<br>");
    }
    private double percent(long passed, int total) { return total == 0 ? 0 : passed * 100d / total; }

    private record PreferenceFixture(PreferenceService service) { }
    private record CaseResult(String dimension, String caseName, boolean passed, String detail) { }
}
