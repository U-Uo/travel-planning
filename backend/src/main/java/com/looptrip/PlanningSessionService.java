package com.looptrip;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class PlanningSessionService {
    private final Map<String, SessionRuntime> sessions = new ConcurrentHashMap<>();
    private final TravelPlanningEngine engine;
    private final PlanningEventSanitizer sanitizer;
    private final Executor executor;
    private final ScheduledExecutorService scheduler;
    private final long heartbeatMillis;
    private final PlanningSessionFileRepository repository;
    private final RevisionPolicy revisionPolicy;
    private final SessionProperties properties;
    private final Clock clock;
    private final PlanningIntentRecognizer intentRecognizer;
    private final PlanningIntentGate intentGate;
    private final PlanningQuestionService questionService;
    private final PreferenceService preferenceService;
    private final PlanningGraphSnapshotCodec snapshotCodec = new PlanningGraphSnapshotCodec(
            new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules());

    @Autowired
    public PlanningSessionService(TravelPlanningEngine engine, PlanningEventSanitizer sanitizer,
                                  Executor planningExecutor, ScheduledExecutorService planningHeartbeatScheduler,
                                  @Value("${looptrip.sse-heartbeat:15s}") Duration heartbeat,
                                  PlanningSessionFileRepository repository, RevisionPolicy revisionPolicy,
                                  SessionProperties properties, Clock clock,
                                  PlanningIntentRecognizer intentRecognizer,
                                  PlanningIntentGate intentGate,
                                  PlanningQuestionService questionService,
                                  PreferenceService preferenceService) {
        this.engine = engine;
        this.sanitizer = sanitizer;
        this.executor = planningExecutor;
        this.scheduler = planningHeartbeatScheduler;
        this.heartbeatMillis = heartbeat.toMillis();
        this.repository = repository;
        this.revisionPolicy = revisionPolicy;
        this.properties = properties;
        this.clock = clock;
        this.intentRecognizer = intentRecognizer;
        this.intentGate = intentGate;
        this.questionService = questionService;
        this.preferenceService = preferenceService;
        if (repository != null)
            for (PlanningSession session : repository.loadAll()) sessions.put(session.id(), runtimeFor(session));
        purgeExpired();
    }

    PlanningSessionService(TravelPlanningEngine engine, PlanningEventSanitizer sanitizer,
                           Executor planningExecutor, ScheduledExecutorService planningHeartbeatScheduler,
                           Duration heartbeat, PlanningSessionFileRepository repository,
                           RevisionPolicy revisionPolicy, SessionProperties properties, Clock clock,
                           PlanningIntentRecognizer intentRecognizer, PlanningIntentGate intentGate,
                           PlanningQuestionService questionService) {
        this(engine, sanitizer, planningExecutor, planningHeartbeatScheduler, heartbeat, repository,
                revisionPolicy, properties, clock, intentRecognizer, intentGate, questionService, null);
    }

    public PlanningSessionService(TravelPlanningEngine engine, PlanningEventSanitizer sanitizer,
                                  Executor planningExecutor, ScheduledExecutorService planningHeartbeatScheduler,
                                  Duration heartbeat) {
        this.engine = engine;
        this.sanitizer = sanitizer;
        this.executor = planningExecutor;
        this.scheduler = planningHeartbeatScheduler;
        this.heartbeatMillis = heartbeat.toMillis();
        this.repository = null;
        this.revisionPolicy = new RevisionPolicy();
        this.properties = new SessionProperties();
        this.clock = Clock.systemUTC();
        this.intentRecognizer = utterance -> PlanningIntent.unknown("测试构造器未配置意图识别器");
        this.intentGate = new PlanningIntentGate();
        this.questionService = (question, request) -> "测试构造器未配置问答服务";
        this.preferenceService = null;
    }

    PlanningSessionService(TravelPlanningEngine engine, PlanningEventSanitizer sanitizer,
                           Executor planningExecutor, ScheduledExecutorService planningHeartbeatScheduler,
                           Duration heartbeat, PlanningSessionFileRepository repository,
                           RevisionPolicy revisionPolicy, SessionProperties properties, Clock clock) {
        this(engine, sanitizer, planningExecutor, planningHeartbeatScheduler, heartbeat,
                repository, revisionPolicy, properties, clock,
                utterance -> PlanningIntent.unknown("测试构造器未配置意图识别器"),
                new PlanningIntentGate(),
                (question, request) -> "测试构造器未配置问答服务");
    }

    public synchronized String start(PlanRequest request) {
        return start(request, "course-demo-user");
    }

    public synchronized String start(PlanRequest request, String rawUserId) {
        purgeExpired();
        if (sessions.size() >= properties.getMaxLive()) {
            throw new SessionCapacityException("当前存活会话已达到上限 " + properties.getMaxLive(),
                    "请等待已有会话过期后重试，或继续使用已有会话");
        }
        String id = UUID.randomUUID().toString();
        PlanningSession session = new PlanningSession(id,
                UserProfileFileRepository.normalizeUserId(rawUserId), request, clock.instant());
        SessionRuntime runtime = runtimeFor(session);
        sessions.put(id, runtime);
        persist(session);
        executor.execute(() -> run(runtime, request, PlanningSeed.empty(), false));
        return id;
    }

    public PlanningSessionSnapshot snapshot(String id) {
        purgeExpired();
        return runtime(id).session().snapshot();
    }

    public SseEmitter subscribe(String id) {
        purgeExpired();
        return runtime(id).pushSink().subscribe();
    }

    public CancelPlanningResponse cancel(String id) {
        SessionRuntime runtime = runtime(id);
        PlanningSession session = runtime.session();
        if (session.state() == PlanningSessionState.RUNNING || session.state() == PlanningSessionState.REVISING
                || session.state() == PlanningSessionState.CREATED) {
            boolean firstRequest = !session.cancellationRequested();
            session.requestCancellation();
            if (firstRequest) runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.CANCEL_REQUESTED,
                    "已收到取消请求，正在收尾当前一轮"));
            persist(session);
            return new CancelPlanningResponse(id, true, "正在收尾当前一轮",
                    session.state(), VersionSummary.from(session.activePlanningVersion()));
        }
        return new CancelPlanningResponse(id, true, "会话已经结束，取消请求已幂等处理",
                session.state(), VersionSummary.from(session.activePlanningVersion()));
    }

    public RevisionPlanningResponse revise(String id, RevisionRequest request) {
        SessionRuntime runtime = runtime(id);
        PlanningSession session = runtime.session();
        if (session.state() == PlanningSessionState.AWAITING_USER) {
            PlanningResumeResponse resumed = resume(id,
                    new PlanningResumeRequest(PlanningResumeAction.REVISE, request));
            return new RevisionPlanningResponse(id, resumed.accepted(), resumed.reason(), resumed.suggestion(),
                    resumed.accepted() ? session.availableVersions().size() + 1 : null, resumed.state());
        }
        if (session.state() != PlanningSessionState.CLOSED) {
            return new RevisionPlanningResponse(id, false, "会话仍在运行，不能续修",
                    "请等待当前规划结束后再提交续修", null, session.state());
        }
        RevisionDecision decision = revisionPolicy.review(session.currentRequest(), request);
        if (!decision.accepted()) {
            return new RevisionPlanningResponse(id, false, decision.reason(), decision.suggestion(), null, session.state());
        }
        PlanningSeed seed = session.seed();
        PreferenceLearningResult learning = null;
        if (preferenceService != null) {
            learning = preferenceService.recordAcceptedRevision(
                    session.userId(), session.id(), decision.diff(), decision.revisedRequest());
        }
        session.beginRevision(decision.revisedRequest(), decision.diff());
        if (learning != null) emitLearning(runtime, learning);
        runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.REVISION_STARTED,
                "续修请求已生效，将在当前活动版本基础上继续规划"));
        persist(session);
        int nextVersion = session.availableVersions().size() + 1;
        executor.execute(() -> run(runtime, decision.revisedRequest(), seed, true));
        return new RevisionPlanningResponse(id, true, decision.reason(), decision.suggestion(),
                nextVersion, session.state());
    }

    public PlanningResumeResponse resume(String id, PlanningResumeRequest request) {
        SessionRuntime runtime = runtime(id);
        PlanningSession session = runtime.session();
        if (request == null || request.action() == null) {
            return resumeRejected(session, false, "恢复动作不能为空", "请选择满意当前方案或提交允许的小范围修改");
        }
        if (session.state() != PlanningSessionState.AWAITING_USER) {
            return resumeRejected(session, false, "当前会话不在等待用户状态", "请等待当前执行结束后再操作");
        }

        DecodedPlanningGraphSnapshot decoded = null;
        if (session.graphSnapshot() != null) {
            try {
                decoded = snapshotCodec.decode(session.graphSnapshot());
            } catch (UnsupportedPlanningSnapshotVersionException exception) {
                return resumeRejected(session, false, exception.getMessage(), "请新建规划会话以使用当前快照版本");
            }
        }

        PlanningUserIntent intent;
        PlanRequest revisedRequest = session.currentRequest();
        PlanningRequestDiff diff = new PlanningRequestDiff(java.util.Map.of());
        if (request.action() == PlanningResumeAction.SATISFIED) {
            intent = new PlanningUserIntent(PlanningResumeAction.SATISFIED, null, diff, java.util.List.of());
        } else {
            RevisionDecision decision = revisionPolicy.review(session.currentRequest(), request.revision());
            if (!decision.accepted()) {
                boolean restart = changesFactIdentity(session.currentRequest(), request.revision());
                return resumeRejected(session, restart, decision.reason(), restart
                        ? "出发地、目的地、开始日期或天数改变后请新建规划会话"
                        : decision.suggestion());
            }
            revisedRequest = decision.revisedRequest();
            diff = decision.diff();
            intent = new PlanningUserIntent(PlanningResumeAction.REVISE, revisedRequest, diff,
                    revisionFeedback(diff));
            PreferenceLearningResult learning = null;
            if (preferenceService != null) {
                learning = preferenceService.recordAcceptedRevision(
                        session.userId(), session.id(), diff, revisedRequest);
            }
            if (learning != null) emitLearning(runtime, learning);
            runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.REVISION_STARTED,
                    "用户修改已接受，将复用既有事实继续生成"));
        }

        session.beginResume(revisedRequest, diff);
        runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.USER_RESUMED,
                request.action() == PlanningResumeAction.SATISFIED
                        ? "用户确认当前方案，继续到结束节点" : "用户提交小范围修改，继续生成"));
        persist(session);
        DecodedPlanningGraphSnapshot snapshotForRun = decoded;
        PlanRequest requestForRun = revisedRequest;
        executor.execute(() -> {
            if (snapshotForRun == null) run(runtime, requestForRun, PlanningSeed.empty(), true);
            else runResume(runtime, snapshotForRun, intent);
        });
        PlanningResult current = session.snapshot().result();
        return new PlanningResumeResponse(id, true, false, false, session.state(),
                request.action() == PlanningResumeAction.SATISFIED ? "已接受当前方案" : "修改已接受",
                request.action() == PlanningResumeAction.SATISFIED ? "正在结束会话" : "正在复用事实生成修订版",
                current == null ? null : current.tripPlan(), current == null ? "" : current.answer());
    }

    private PlanningResumeResponse resumeRejected(PlanningSession session, boolean restartRequired,
                                                   String reason, String suggestion) {
        PlanningResult current = session.snapshot().result();
        return new PlanningResumeResponse(session.id(), false,
                session.state() == PlanningSessionState.AWAITING_USER, restartRequired, session.state(),
                reason, suggestion, current == null ? null : current.tripPlan(),
                current == null ? "" : current.answer());
    }

    private boolean changesFactIdentity(PlanRequest current, RevisionRequest revision) {
        if (revision == null) return false;
        return revision.origin() != null && !revision.origin().strip().equals(current.origin())
                || revision.destination() != null && !revision.destination().strip().equals(current.destination())
                || revision.startDate() != null && !revision.startDate().equals(current.startDate())
                || revision.days() != null && revision.days() != current.days();
    }

    private java.util.List<String> revisionFeedback(PlanningRequestDiff diff) {
        if (diff == null || diff.changes().isEmpty()) return java.util.List.of("按用户最新要求修订方案");
        return diff.changes().entrySet().stream()
                .map(entry -> "用户修改 " + entry.getKey() + "：" + entry.getValue().before()
                        + " → " + entry.getValue().after())
                .toList();
    }

    public PreferenceConfirmationResult confirmPreference(String id, String candidateId, boolean remember) {
        SessionRuntime runtime = runtime(id);
        if (preferenceService == null)
            return new PreferenceConfirmationResult(false, "偏好学习服务未启用", null, null);
        PreferenceConfirmationResult result = preferenceService.confirm(runtime.session().userId(), candidateId, remember);
        if (result.accepted() && result.preference() != null) {
            ConfirmedPreference preference = result.preference();
            runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.PREFERENCE_CONFIRMED,
                    "用户已确认保存偏好", preferenceDetails(preference, "CONFIRMED")));
        } else if (result.accepted() && result.candidate() != null) {
            PreferenceCandidate candidate = result.candidate();
            runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.PREFERENCE_FORGOTTEN,
                    "用户选择不保存该偏好候选", java.util.Map.of(
                            "preferenceId", candidate.id(),
                            "preferenceField", candidate.field(),
                            "preferenceContent", candidate.content(),
                            "preferenceCondition", candidate.condition(),
                            "preferenceState", "DISMISSED")));
        }
        persist(runtime.session());
        return result;
    }

    public UserPreferenceData exportProfile(String userId) {
        return preferenceService.export(userId);
    }

    public boolean deletePreference(String id, String preferenceId, String callerId) {
        SessionRuntime runtime = authorizedRuntime(id, callerId);
        boolean deleted = preferenceService.deletePreference(runtime.session().userId(), preferenceId);
        if (deleted) runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.PREFERENCE_FORGOTTEN,
                "用户已删除偏好", java.util.Map.of("preferenceId", preferenceId,
                        "preferenceState", "DELETED")));
        persist(runtime.session());
        return deleted;
    }

    public void clearProfile(String id, String callerId) {
        SessionRuntime runtime = authorizedRuntime(id, callerId);
        UserPreferenceData before = preferenceService.export(runtime.session().userId());
        preferenceService.clear(runtime.session().userId());
        for (ConfirmedPreference item : before.confirmedPreferences()) {
            runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.PREFERENCE_FORGOTTEN,
                    "用户已清空画像中的偏好", preferenceDetails(item, "CLEARED")));
        }
        persist(runtime.session());
    }

    public UserPreferenceData setLearningEnabled(String userId, boolean enabled) {
        return preferenceService.setLearningEnabled(userId, enabled);
    }

    public RollbackPlanningResponse rollback(String id, int version) {
        SessionRuntime runtime = runtime(id);
        PlanningSession session = runtime.session();
        if (session.state() != PlanningSessionState.CLOSED) {
            return new RollbackPlanningResponse(id, false, "运行中的会话不能回滚",
                    "请等待当前规划结束后再回滚", null, session.availableVersions(), null);
        }
        PlanningVersion selected = session.rollback(version);
        if (selected == null) {
            return new RollbackPlanningResponse(id, false, "指定版本不存在",
                    "请选择可用版本列表中的版本", session.snapshot().activeVersion(),
                    session.availableVersions(), null);
        }
        runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.ROLLBACK_COMPLETED,
                "已回滚到版本 " + version + "，未重新调用模型"));
        persist(session);
        return new RollbackPlanningResponse(id, true, "回滚完成", "当前结果已切换到保存版本",
                version, session.availableVersions(), VersionSummary.from(selected));
    }

    public PlanningChatResponse chat(String id, PlanningChatRequest request) {
        SessionRuntime runtime = runtime(id);
        PlanningSession session = runtime.session();
        if (request == null) throw new IllegalArgumentException("聊天请求不能为空");

        PlanningIntent intent;
        if (request.confirmed()) {
            intent = session.consumePendingIntent();
            if (intent == null) {
                PlanningIntent empty = PlanningIntent.unknown("没有等待确认的操作");
                return recordChat(session, request, empty,
                        PlanningIntentGateDecisionType.CLARIFICATION,
                        "当前没有等待确认的操作，请先说明你想怎样修改行程", null);
            }
        } else {
            session.consumePendingIntent();
            if (request.utterance() == null || request.utterance().isBlank())
                throw new IllegalArgumentException("utterance 不能为空");
            intent = intentRecognizer.recognize(request.utterance(),
                    session.snapshot().conversationHistory());
            emitIntent(runtime, intent);
        }

        PlanningIntentGateDecision gate = intentGate.decide(intent, session.currentRequest(),
                session.snapshot().activeVersion(), request.confirmed());
        if (gate.decision() == PlanningIntentGateDecisionType.AWAITING_CONFIRMATION) {
            session.rememberPendingIntent(intent);
            return recordChat(session, request, intent, gate.decision(), gate.text(), null);
        }
        if (gate.decision() != PlanningIntentGateDecisionType.DIRECT_EXECUTION) {
            return recordChat(session, request, intent, gate.decision(), gate.text(), null);
        }
        Object result = dispatchIntent(id, session, intent);
        return recordChat(session, request, intent, gate.decision(),
                operationText(intent, result), result);
    }

    private PlanningChatResponse recordChat(PlanningSession session, PlanningChatRequest request,
                                            PlanningIntent intent,
                                            PlanningIntentGateDecisionType decision,
                                            String text, Object operationResult) {
        String userText = request.confirmed() ? "确认执行" : request.utterance().strip();
        session.addConversationTurn(new PlanningConversationTurn(userText, request.confirmed(),
                intent.action(), decision, intent.echo(), text, clock.instant()));
        persist(session);
        return new PlanningChatResponse(session.id(), intent, decision, text, operationResult);
    }

    private Object dispatchIntent(String id, PlanningSession session, PlanningIntent intent) {
        PlanningIntentSlots slots = intent.slots();
        return switch (intent.action()) {
            case CANCEL -> cancel(id);
            case ROLLBACK -> {
                Integer requested = slots.version();
                int target = requested == null
                        ? (session.snapshot().activeVersion() == null ? 0 : session.snapshot().activeVersion() - 1)
                        : requested;
                if (target < 1) {
                    yield new RollbackPlanningResponse(id, false, "没有可回滚的上一版",
                            "请先完成至少两个版本，或明确指定现有版本", session.snapshot().activeVersion(),
                            session.availableVersions(), null);
                }
                yield rollback(id, target);
            }
            case REVISE_BUDGET -> revise(id, revision(slots.budget(), null, null, null));
            case REVISE_HOTEL_PRICE -> revise(id, revision(null, slots.maxHotelPrice(), null, null));
            case ADD_MUST_VISIT -> {
                java.util.List<String> combined = new java.util.ArrayList<>(session.currentRequest().mustVisit());
                slots.mustVisit().stream().filter(item -> !combined.contains(item)).forEach(combined::add);
                yield revise(id, revision(null, null, null, java.util.List.copyOf(combined)));
            }
            case ADJUST_PACE -> revise(id, revision(null, null, slots.pacePreference(), null));
            case ASK_QUESTION -> questionService.answer(slots.question(), session.currentRequest(),
                    session.snapshot().conversationHistory());
            default -> throw new IllegalStateException("门错误地派发了不可执行动作 " + intent.action());
        };
    }

    private RevisionRequest revision(java.math.BigDecimal budget, java.math.BigDecimal hotel,
                                     String preferences, java.util.List<String> mustVisit) {
        return new RevisionRequest(null, null, null, null, budget, hotel,
                preferences, null, mustVisit);
    }

    private void emitIntent(SessionRuntime runtime, PlanningIntent intent) {
        runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.INTENT_RECOGNIZED,
                intent.echo().isBlank() ? "已识别用户意图" : intent.echo(),
                java.util.Map.of("action", intent.action().name(), "slots", intent.slots(),
                        "echo", intent.echo())));
    }

    private String operationText(PlanningIntent intent, Object result) {
        if (result instanceof RevisionPlanningResponse response)
            return response.reason() + "；" + response.suggestion();
        if (result instanceof CancelPlanningResponse response) return response.message();
        if (result instanceof RollbackPlanningResponse response)
            return response.reason() + "；" + response.suggestion();
        if (result instanceof String answer) return answer;
        return intent.echo();
    }

    boolean isCancellationRequested(String id) {
        SessionRuntime runtime = sessions.get(id);
        return runtime != null && runtime.session().cancellationRequested();
    }

    private void run(SessionRuntime runtime, PlanRequest request, PlanningSeed seed, boolean revision) {
        PlanningSession session = runtime.session();
        if (!revision) session.running();
        persist(session);
        try (PlanningSessionContext.Scope ignored =
                     PlanningSessionContext.bind(session.id(), session.userId(), session::cancellationRequested)) {
            PlanningEngineExecution execution = engine.planUntilInterrupt(request, seed, runtime.pushSink());
            if (execution == null) {
                PlanningResult legacyResult = revision
                        ? engine.plan(request, seed, runtime.pushSink())
                        : engine.plan(request, runtime.pushSink());
                finishTerminal(runtime, legacyResult);
                return;
            }
            PlanningResult result = execution.result();
            if (execution.awaitingUser()) {
                session.awaiting(result, snapshotCodec.encode(execution.currentNode(), execution.checkpointState()));
                return;
            }
            finishTerminal(runtime, result);
        } catch (IllegalArgumentException exception) {
            session.failed("BAD_REQUEST", safeMessage(exception, "规划请求无效"));
            runtime.pushSink().publishTerminal(0, "规划请求未通过校验");
        } catch (ModelCallException exception) {
            session.failed("MODEL_CALL_FAILED", safeMessage(exception, "模型调用失败，请稍后重试"));
            runtime.pushSink().publishTerminal(0, "模型调用失败");
        } catch (RuntimeException exception) {
            session.failed("PLANNING_FAILED", "规划执行失败，请稍后重试");
            runtime.pushSink().publishTerminal(0, "规划执行失败");
        } finally {
            persist(session);
            if (session.state() != PlanningSessionState.AWAITING_USER) runtime.pushSink().complete();
        }
    }

    private void runResume(SessionRuntime runtime, DecodedPlanningGraphSnapshot snapshot,
                           PlanningUserIntent intent) {
        PlanningSession session = runtime.session();
        try (PlanningSessionContext.Scope ignored =
                     PlanningSessionContext.bind(session.id(), session.userId(), session::cancellationRequested)) {
            PlanningEngineExecution execution = engine.resume(
                    snapshot.state(), snapshot.currentNode(), intent, runtime.pushSink());
            PlanningResult result = execution.result();
            if (execution.awaitingUser()) {
                session.awaiting(result, snapshotCodec.encode(execution.currentNode(), execution.checkpointState()));
            } else {
                finishTerminal(runtime, result);
            }
        } catch (IllegalArgumentException exception) {
            session.failed("BAD_REQUEST", safeMessage(exception, "恢复请求无效"));
            runtime.pushSink().publishTerminal(0, "恢复请求未通过校验");
        } catch (ModelCallException exception) {
            session.failed("MODEL_CALL_FAILED", safeMessage(exception, "模型调用失败，请稍后重试"));
            runtime.pushSink().publishTerminal(0, "模型调用失败");
        } catch (RuntimeException exception) {
            session.failed("PLANNING_FAILED", safeMessage(exception, "规划恢复失败，请新建会话"));
            runtime.pushSink().publishTerminal(0, "规划恢复失败");
        } finally {
            persist(session);
            if (session.state() != PlanningSessionState.AWAITING_USER) runtime.pushSink().complete();
        }
    }

    private void finishTerminal(SessionRuntime runtime, PlanningResult result) {
        runtime.session().completed(result);
        if (result.terminalState() == TerminalState.CANCELLED) {
            runtime.pushSink().emit(new PlanningEvent(result.roundsUsed(), PlanningEventType.CANCELLED,
                    "规划已取消，当前最好版本已保留"));
        } else {
            runtime.pushSink().publishTerminal(result.roundsUsed(), "规划已结束，请读取会话快照");
        }
    }

    private void emitLearning(SessionRuntime runtime, PreferenceLearningResult learning) {
        for (PreferenceCandidate candidate : learning.candidates()) {
            runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.PREFERENCE_LEARNED,
                    candidate.condition().isBlank()
                            ? "发现稳定偏好，请确认是否记住"
                            : "发现带适用条件的稳定偏好，请确认是否记住",
                    java.util.Map.of("preferenceId", candidate.id(),
                            "preferenceField", candidate.field(),
                            "preferenceContent", candidate.content(),
                            "preferenceCondition", candidate.condition(),
                            "preferenceState", candidate.state().name())));
        }
        for (ConfirmedPreference forgotten : learning.forgotten()) {
            runtime.pushSink().emit(new PlanningEvent(0, PlanningEventType.PREFERENCE_FORGOTTEN,
                    "相反修改已删除旧偏好", preferenceDetails(forgotten, "OPPOSITE_REVISION")));
        }
    }

    private java.util.Map<String, Object> preferenceDetails(ConfirmedPreference preference, String state) {
        return java.util.Map.of("preferenceId", preference.id(),
                "preferenceField", preference.field(),
                "preferenceContent", preference.content(),
                "preferenceCondition", preference.condition(),
                "preferenceState", state,
                "confidence", preference.confidence());
    }

    private SessionRuntime runtimeFor(PlanningSession session) {
        return new SessionRuntime(session, new SsePlanningEventSink(session, sanitizer, scheduler, heartbeatMillis));
    }

    private String safeMessage(RuntimeException exception, String fallback) {
        return exception.getMessage() == null || exception.getMessage().isBlank() ? fallback : exception.getMessage();
    }

    private SessionRuntime runtime(String id) {
        SessionRuntime runtime = sessions.get(id);
        if (runtime == null) throw new PlanningSessionNotFoundException(id);
        return runtime;
    }

    private SessionRuntime authorizedRuntime(String id, String callerId) {
        SessionRuntime runtime = runtime(id);
        if (!runtime.session().userId().equals(UserProfileFileRepository.normalizeUserId(callerId))) {
            throw new SessionAccessDeniedException(id);
        }
        return runtime;
    }

    private synchronized void purgeExpired() {
        Instant cutoff = clock.instant().minus(properties.getTtl());
        for (SessionRuntime runtime : sessions.values()) {
            PlanningSession session = runtime.session();
            if (session.updatedAt().isBefore(cutoff)) {
                sessions.remove(session.id(), runtime);
                if (repository != null) repository.delete(session.id());
            }
        }
    }

    private void persist(PlanningSession session) {
        if (repository != null) repository.save(session);
    }

    private record SessionRuntime(PlanningSession session, SsePlanningEventSink pushSink) { }
}

