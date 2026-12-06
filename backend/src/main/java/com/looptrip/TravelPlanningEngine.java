package com.looptrip;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.looptrip.graph.GraphDefinition;
import com.looptrip.graph.GraphExecutionResult;
import com.looptrip.graph.LightGraph;
import com.looptrip.graph.NodeFailure;
import com.looptrip.graph.NodeFailureType;
import com.looptrip.graph.NodeSpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class TravelPlanningEngine {
    private static final int MAX_ALLOWED_ROUNDS = 5;
    private static final int MAX_TECHNICAL_RETRIES = 2;
    private static final long RETRY_BACKOFF_MILLIS = 500;
    private static final int MAX_GRAPH_STEPS = 25;
    static final String PREFLIGHT_NODE = TravelGraphFactory.PREFLIGHT;
    static final String FLIGHTS_NODE = TravelGraphFactory.FLIGHTS;
    static final String HOTELS_NODE = TravelGraphFactory.HOTELS;
    static final String ATTRACTIONS_NODE = TravelGraphFactory.ATTRACTIONS;
    static final String WEATHER_NODE = TravelGraphFactory.WEATHER;
    static final String GENERATE_NODE = TravelGraphFactory.GENERATE;
    static final String VALIDATE_NODE = TravelGraphFactory.VALIDATE;
    static final String AWAIT_USER_NODE = TravelGraphFactory.AWAIT_USER;

    private final PlanGenerator planGenerator;
    private final BasicContractReview basicContractReview;
    private final TripPlanFormatter tripPlanFormatter;
    private final TripPlanConstraintReview constraintReview;
    private final PlanningPreflight preflight;
    private final PlanningGuardrails guardrails;
    private final EstimatedTokenCounter tokenCounter;
    private final Clock clock;
    private final RetrySleeper retrySleeper;
    private final PlanningCancellationSignal cancellationSignal;
    private final PlanningFactQueries factQueries;
    private final PlanningFactProperties factProperties;
    private final ExecutorService toolExecutor;
    private final TravelGraphFactory graphFactory;

    @Autowired
    public TravelPlanningEngine(PlanGenerator planGenerator, BasicContractReview basicContractReview,
                                TripPlanFormatter tripPlanFormatter, TripPlanConstraintReview constraintReview,
                                PlanningPreflight preflight, PlanningGuardrails guardrails,
                                EstimatedTokenCounter tokenCounter, Clock clock, RetrySleeper retrySleeper,
                                PlanningCancellationSignal cancellationSignal,
                                PlanningFactQueries factQueries, PlanningFactProperties factProperties,
                                @Qualifier("toolExecutor") ExecutorService toolExecutor,
                                TravelGraphFactory graphFactory) {
        this.planGenerator = planGenerator;
        this.basicContractReview = basicContractReview;
        this.tripPlanFormatter = tripPlanFormatter;
        this.constraintReview = constraintReview;
        this.preflight = preflight;
        this.guardrails = guardrails;
        this.tokenCounter = tokenCounter;
        this.clock = clock;
        this.retrySleeper = retrySleeper;
        this.cancellationSignal = cancellationSignal;
        this.factQueries = factQueries;
        this.factProperties = factProperties;
        this.toolExecutor = toolExecutor;
        this.graphFactory = graphFactory;
    }

    public TravelPlanningEngine(PlanGenerator planGenerator, BasicContractReview basicContractReview,
                                TripPlanFormatter tripPlanFormatter, TripPlanConstraintReview constraintReview,
                                PlanningPreflight preflight, PlanningGuardrails guardrails,
                                EstimatedTokenCounter tokenCounter, Clock clock, RetrySleeper retrySleeper,
                                PlanningCancellationSignal cancellationSignal,
                                PlanningFactQueries factQueries, PlanningFactProperties factProperties,
                                ExecutorService toolExecutor) {
        this(planGenerator, basicContractReview, tripPlanFormatter, constraintReview, preflight, guardrails,
                tokenCounter, clock, retrySleeper, cancellationSignal, factQueries, factProperties,
                toolExecutor, new TravelGraphFactory());
    }

    public TravelPlanningEngine(PlanGenerator planGenerator, BasicContractReview basicContractReview,
                                TripPlanFormatter tripPlanFormatter, TripPlanConstraintReview constraintReview,
                                PlanningPreflight preflight, PlanningGuardrails guardrails,
                                EstimatedTokenCounter tokenCounter, Clock clock, RetrySleeper retrySleeper,
                                PlanningCancellationSignal cancellationSignal) {
        this(planGenerator, basicContractReview, tripPlanFormatter, constraintReview, preflight, guardrails,
                tokenCounter, clock, retrySleeper, cancellationSignal, PlanningFactQueries.compatibility(),
                new PlanningFactProperties(), ForkJoinPool.commonPool(), new TravelGraphFactory());
    }

    public TravelPlanningEngine(PlanGenerator planGenerator, BasicContractReview basicContractReview,
                                TripPlanFormatter tripPlanFormatter, TripPlanConstraintReview constraintReview,
                                PlanningPreflight preflight, PlanningGuardrails guardrails,
                                EstimatedTokenCounter tokenCounter, Clock clock, RetrySleeper retrySleeper) {
        this(planGenerator, basicContractReview, tripPlanFormatter, constraintReview, preflight, guardrails,
                tokenCounter, clock, retrySleeper, (request, nextRound) -> false);
    }

    // 第五章脚本化回放继续走同一引擎；生产环境使用完整注入构造器。
    public TravelPlanningEngine(PlanGenerator planGenerator, BasicContractReview basicContractReview,
                                TripPlanFormatter tripPlanFormatter, TripPlanConstraintReview constraintReview) {
        this(planGenerator, basicContractReview, tripPlanFormatter, constraintReview,
                request -> PlanningPreflightResult.proceed(), new PlanningGuardrails(new PlanningProperties()),
                new EstimatedTokenCounter(new ObjectMapper().findAndRegisterModules()), Clock.systemUTC(), new RetrySleeper(),
                (request, nextRound) -> false);
    }

    public PlanningResult plan(PlanRequest request) {
        return plan(request, PlanningSeed.empty(), event -> { });
    }

    public PlanningResult plan(PlanRequest request, PlanningEventSink pushSink) {
        return plan(request, PlanningSeed.empty(), pushSink);
    }

    public PlanningResult plan(PlanRequest request, PlanningSeed seed) {
        return plan(request, seed, event -> { });
    }

    public PlanningResult plan(PlanRequest request, PlanningSeed seed, PlanningEventSink pushSink) {
        PlanningEngineExecution execution = planUntilInterrupt(request, seed, pushSink);
        if (execution.awaitingUser()) {
            execution = resume(execution.checkpointState(), execution.currentNode(),
                    new PlanningUserIntent(PlanningResumeAction.SATISFIED, null,
                            new PlanningRequestDiff(Map.of()), List.of()), pushSink);
        }
        if (execution.result() == null) throw new IllegalStateException("Planning graph ended without a result");
        return execution.result();
    }

    PlanningEngineExecution planUntilInterrupt(PlanRequest request, PlanningSeed seed, PlanningEventSink pushSink) {
        validate(request);
        PlanningSeed effectiveSeed = seed == null ? PlanningSeed.empty() : seed;
        CollectingEventSink historySink = new CollectingEventSink();
        EventSink eventSink = new CompositePlanningEventSink(historySink, pushSink);
        PlanningGraphState initialState = PlanningGraphState.initial(request, effectiveSeed, historySink, eventSink);
        GraphExecutionResult<PlanningGraphState> execution = new LightGraph().executeUntilInterrupt(
                graphDefinition(), initialState, toolExecutor);
        return execution(execution);
    }

    PlanningEngineExecution resume(PlanningGraphCheckpointState checkpoint, String currentNode,
                                   PlanningUserIntent intent, PlanningEventSink pushSink) {
        if (checkpoint == null) throw new IllegalArgumentException("Planning checkpoint is required");
        if (!AWAIT_USER_NODE.equals(currentNode))
            throw new IllegalArgumentException("Planning checkpoint is not at awaitUser");
        CollectingEventSink historySink = new CollectingEventSink();
        EventSink eventSink = new CompositePlanningEventSink(historySink, pushSink);
        PlanningGraphState restored = PlanningGraphState.restore(checkpoint, historySink, eventSink)
                .withUserIntent(intent);
        GraphExecutionResult<PlanningGraphState> execution = new LightGraph().resume(
                graphDefinition(), restored, currentNode, toolExecutor);
        return execution(execution);
    }

    private PlanningEngineExecution execution(GraphExecutionResult<PlanningGraphState> execution) {
        PlanningGraphState state = execution.state();
        if (state.result() == null) throw new IllegalStateException("Planning graph ended without a result");
        return new PlanningEngineExecution(execution.interrupted(), state.result(), execution.currentNode(),
                execution.interrupted() ? state.checkpoint() : null);
    }

    GraphDefinition<PlanningGraphState, PlanningStateDelta> graphDefinition() {
        List<NodeSpec<PlanningGraphState, PlanningStateDelta>> nodes = List.of(
                new NodeSpec<>(PREFLIGHT_NODE, this::runPreflightNode),
                factNode(FLIGHTS_NODE, FactSource.FLIGHTS, this::queryFlights),
                factNode(HOTELS_NODE, FactSource.HOTELS, this::queryHotels),
                factNode(ATTRACTIONS_NODE, FactSource.ATTRACTIONS, this::queryAttractions),
                factNode(WEATHER_NODE, FactSource.WEATHER, this::queryWeather),
                new NodeSpec<>(GENERATE_NODE, this::runGenerateNode),
                new NodeSpec<>(VALIDATE_NODE, this::runValidateNode),
                new NodeSpec<>(AWAIT_USER_NODE, this::runAwaitUserNode));
        return graphFactory.create(nodes, factProperties.getNodeTimeout(), factProperties.getGroupTimeout(),
                state -> cancellationSignal.isCancellationRequested(
                        state.request(), state.snapshots().size() + 1), MAX_GRAPH_STEPS);
    }

    private NodeSpec<PlanningGraphState, PlanningStateDelta> factNode(
            String nodeId, FactSource source,
            java.util.function.Function<PlanningGraphState, FactSourceResult<?>> query) {
        return new NodeSpec<>(nodeId,
                state -> completedFact(state, nodeId, source, query.apply(state)),
                (state, failure) -> completedFact(state, nodeId, source,
                        factFailure(state, source, failure)));
    }

    private PlanningStateDelta completedFact(PlanningGraphState state, String nodeId, FactSource source,
                                             FactSourceResult<?> result) {
        boolean degraded = !result.available();
        String reason = result.reason().isBlank() ? result.status().name() : result.reason();
        SafeEventSink.emit(state.eventSink(), new PlanningEvent(1, PlanningEventType.TOOL_CALLED,
                nodeId + (degraded ? " 查询已降级：" + reason : " 查询完成，返回 " + result.data().size() + " 条"),
                Map.of("nodeId", nodeId, "phase", "COMPLETED",
                        "outcome", degraded ? "DEGRADED" : "DONE",
                        "reason", reason, "resultCount", result.data().size())));
        return PlanningStateDelta.fact(source, result);
    }
    private PlanningStateDelta runPreflightNode(PlanningGraphState state) {
        PlanningPreflightResult preflightResult = preflight.check(state.request());
        if (!preflightResult.allowed()) {
            return PlanningStateDelta.terminal(PlanningGraphSignal.PREFLIGHT_STOPPED,
                    preflightStopped(preflightResult));
        }
        SafeEventSink.emit(state.eventSink(), new PlanningEvent(0, PlanningEventType.PREFLIGHT_PASSED,
                "预检通过，准备开始规划"));
        return PlanningStateDelta.signal(PlanningGraphSignal.PREFLIGHT_ALLOWED);
    }

    private FactSourceResult<?> queryFlights(PlanningGraphState state) {
        return queryFacts(state, FactSource.FLIGHTS, true, () -> factQueries.flights(state.request()));
    }

    private FactSourceResult<?> queryHotels(PlanningGraphState state) {
        return queryFacts(state, FactSource.HOTELS, true, () -> factQueries.hotels(state.request()));
    }

    private FactSourceResult<?> queryAttractions(PlanningGraphState state) {
        return queryFacts(state, FactSource.ATTRACTIONS, false, () -> factQueries.attractions(state.request()));
    }

    private FactSourceResult<?> queryWeather(PlanningGraphState state) {
        @SuppressWarnings("unchecked")
        FactSourceResult<WeatherFact> result = (FactSourceResult<WeatherFact>)
                queryFacts(state, FactSource.WEATHER, false, () -> factQueries.weather(state.request()));
        if (result.available() && !factQueries.compatibilityMode()) {
            long coveredDates = result.data().stream().map(WeatherFact::date).distinct().count();
            if (coveredDates < state.request().days()) {
                SafeEventSink.emit(state.eventSink(), new PlanningEvent(1, PlanningEventType.TOOL_CALLED,
                        "weather 数据不完整：仅覆盖 " + coveredDates + "/" + state.request().days() + " 天"));
                return new FactSourceResult<>(FactSourceStatus.NO_DATA, result.data(),
                        "weather snapshot covers " + coveredDates + " of " + state.request().days() + " requested days",
                        result.attempts());
            }
        }
        return result;
    }

    private <T> FactSourceResult<T> queryFacts(PlanningGraphState state, FactSource source,
                                               boolean required, Supplier<List<T>> query) {
        int maxAttempts = required ? 2 : 1;
        RuntimeException last = null;
        try (PlanningEventContext.Scope ignored = PlanningEventContext.bind(1, state.eventSink())) {
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                try {
                    List<T> values = query.get();
                    // Legacy scripted engine constructors do not own fact dependencies.
                    if (values == null) return FactSourceResult.available(List.of(), attempt);
                    if (values.isEmpty()) {
                        return FactSourceResult.noData(source.name().toLowerCase()
                                + " returned no matching snapshot data", attempt);
                    }
                    return FactSourceResult.available(values, attempt);
                } catch (RuntimeException exception) {
                    last = exception;
                }
            }
        }
        String detail = last == null || last.getMessage() == null || last.getMessage().isBlank()
                ? "query failed" : last.getMessage();
        SafeEventSink.emit(state.eventSink(), new PlanningEvent(1, PlanningEventType.TOOL_CALLED,
                source.name().toLowerCase() + " 查询失败：" + detail));
        return FactSourceResult.failed(source.name().toLowerCase() + " failed: " + detail, maxAttempts);
    }

    private FactSourceResult<?> factFailure(PlanningGraphState state, FactSource source, NodeFailure failure) {
        String name = source.name().toLowerCase();
        if (failure.type() == NodeFailureType.TIMED_OUT) {
            SafeEventSink.emit(state.eventSink(), new PlanningEvent(1, PlanningEventType.TOOL_CALLED,
                    name + " 查询超时，已采用明确降级结果"));
            return FactSourceResult.timedOut(name + " exceeded the fixed fact-query deadline");
        }
        if (failure.type() == NodeFailureType.CANCELLED) {
            SafeEventSink.emit(state.eventSink(), new PlanningEvent(1, PlanningEventType.TOOL_CALLED,
                    name + " 查询已取消，结果不会写入规划状态"));
            return FactSourceResult.cancelled(name + " was cancelled before join completion");
        }
        String detail = failure.cause() == null || failure.cause().getMessage() == null
                ? "unexpected query failure" : failure.cause().getMessage();
        SafeEventSink.emit(state.eventSink(), new PlanningEvent(1, PlanningEventType.TOOL_CALLED,
                name + " 查询失败：" + detail));
        return FactSourceResult.failed(name + " failed: " + detail, 1);
    }

    private PlanningStateDelta runGenerateNode(PlanningGraphState state) {
        int nextRound = state.snapshots().size() + 1;
        if (cancellationSignal.isCancellationRequested(state.request(), nextRound)) {
            return PlanningStateDelta.terminal(PlanningGraphSignal.CANCELLED,
                    cancelled(state.bestRound(), state.snapshots()));
        }
        List<String> requiredFactFailures = state.facts().requiredFailures();
        if (!requiredFactFailures.isEmpty()) {
            StopReport report = new StopReport("F1_REQUIRED_FACTS", "必需旅行事实不可用",
                    String.join("；", requiredFactFailures), "请调整出发地、目的地或酒店限价后重新规划");
            SafeEventSink.emit(state.eventSink(), new PlanningEvent(nextRound, PlanningEventType.GUARD_TRIGGERED,
                    report.guardCode() + "：" + report.reason()));
            return PlanningStateDelta.terminal(PlanningGraphSignal.GUARDED,
                    guardedWithoutCandidate(state, report));
        }

        // Business-round guard entry. Graph steps and technical retry attempts never call beforeRound.
        GuardrailDecision guard = guardrails.beforeRound(state.ledger().snapshot(), state.request().maxRounds());
        if (!guard.allowed()) {
            SafeEventSink.emit(state.eventSink(), new PlanningEvent(nextRound, PlanningEventType.GUARD_TRIGGERED,
                    guard.stopReport().guardCode() + "：" + guard.stopReport().reason()));
            return PlanningStateDelta.terminal(PlanningGraphSignal.GUARDED,
                    guarded(state.bestRound(), state.snapshots(), guard.stopReport()));
        }

        int round = state.snapshots().size() + 1;
        SafeEventSink.emit(state.eventSink(), new PlanningEvent(round, PlanningEventType.ROUND_STARTED,
                "开始第 " + round + " 轮候选生成"));
        RoundSnapshot previousRound = state.previousRound();
        List<String> feedback = !state.userFeedback().isEmpty()
                ? state.userFeedback()
                : previousRound == null ? state.seed().problems() : previousRound.feedback();
        PlanGenerationInput input = new PlanGenerationInput(state.request(), round,
                previousRound == null ? state.seed().previousPlan() : previousRound.tripPlan(),
                feedback, state.facts());

        Instant roundStartedAt = clock.instant();
        GeneratedPlan generated = generateWithTechnicalRetry(input, state.eventSink());
        SafeEventSink.emit(state.eventSink(), new PlanningEvent(round, PlanningEventType.GENERATION_COMPLETED,
                "第 " + round + " 轮候选生成完成",
                Map.of("elapsedMs", generated.elapsedMs(), "model", generated.model())));
        return PlanningStateDelta.generated(input, generated, roundStartedAt);
    }

    private PlanningStateDelta runValidateNode(PlanningGraphState state) {
        PlanGenerationInput input = state.generationInput();
        GeneratedPlan generated = state.generatedPlan();
        int round = input.round();
        BasicReviewResult basicReview = basicContractReview.review(
                generated.tripPlan(), state.request(), generated.generationProblems());
        ConstraintReviewResult constraints = generated.tripPlan() == null
                ? new ConstraintReviewResult(true, List.of(), List.of())
                : constraintReview.review(state.request(), generated.tripPlan());
        List<String> problems = new ArrayList<>(basicReview.problems());
        problems.addAll(constraints.feedbackProblems());
        boolean passed = problems.isEmpty();
        SafeEventSink.emit(state.eventSink(), new PlanningEvent(round, PlanningEventType.REVIEW_COMPLETED,
                passed ? "契约层与 HARD 交付层检查通过" : "两层检查发现 " + problems.size() + " 个需修正问题",
                Map.of("passed", passed, "problemsCount", problems.size())));

        List<String> feedback = passed ? List.of() : List.copyOf(problems);
        if (!passed) SafeEventSink.emit(state.eventSink(), new PlanningEvent(round, PlanningEventType.FEEDBACK_PREPARED,
                "反馈已写入返工单：" + String.join("；", feedback)));
        if (passed) SafeEventSink.emit(state.eventSink(), new PlanningEvent(round, PlanningEventType.PLANNING_FINISHED,
                "契约层与 HARD 交付层验收通过"));

        long roundElapsedMillis = Math.max(0, Duration.between(state.roundStartedAt(), clock.instant()).toMillis());
        long estimatedTokens = tokenCounter.estimateCharactersAsTokens(input, generated);
        RoundSnapshot currentRound = new RoundSnapshot(state.request(), round, input, generated.tripPlan(),
                tripPlanFormatter.toMarkdown(generated.tripPlan()), problems, constraints.checks(), feedback,
                generated.model(), generated.elapsedMs(), state.historySink().forRound(round),
                estimatedTokens, roundElapsedMillis);
        RoundSnapshot bestRound = isBetter(currentRound, state.bestRound()) ? currentRound : state.bestRound();
        PlanningRoundLedgerEntry ledgerEntry = new PlanningRoundLedgerEntry(round, estimatedTokens,
                roundElapsedMillis, hardFailureFingerprint(constraints.checks()));
        return PlanningStateDelta.validated(currentRound, ledgerEntry, bestRound, passed);
    }

    private PlanningStateDelta runAwaitUserNode(PlanningGraphState state) {
        PlanningUserIntent intent = state.userIntent();
        if (intent == null || !intent.present()) {
            RoundSnapshot selected = state.bestRound() == null ? state.previousRound() : state.bestRound();
            PlanningResult awaiting = result(selected, PlanningStatus.AWAITING_USER, null,
                    "规划已通过验收，等待用户确认或提出小范围修改", null, state.snapshots());
            SafeEventSink.emit(state.eventSink(), new PlanningEvent(state.snapshots().size(),
                    PlanningEventType.AWAITING_USER, "规划已通过验收，等待用户确认"));
            return PlanningStateDelta.awaiting(awaiting);
        }
        if (intent.action() == PlanningResumeAction.SATISFIED) {
            RoundSnapshot selected = state.bestRound() == null ? state.previousRound() : state.bestRound();
            return PlanningStateDelta.terminal(PlanningGraphSignal.USER_SATISFIED,
                    success(selected, state.snapshots()));
        }
        if (intent.action() != PlanningResumeAction.REVISE || intent.revisedRequest() == null)
            throw new IllegalArgumentException("Unsupported planning resume intent");
        ensureFactsRemainReusable(state.request(), intent.revisedRequest());
        return PlanningStateDelta.revise(intent, state.userRevisionCount() + 1);
    }

    private void ensureFactsRemainReusable(PlanRequest before, PlanRequest after) {
        if (!before.origin().equals(after.origin()) || !before.destination().equals(after.destination())
                || !before.startDate().equals(after.startDate()) || before.days() != after.days()) {
            throw new IllegalArgumentException("出发地、目的地、开始日期或天数改变后不能复用旧事实，请新建规划会话");
        }
    }
    private GeneratedPlan generateWithTechnicalRetry(PlanGenerationInput input, EventSink eventSink) {
        ModelCallException last = null;
        for (int attempt = 1; attempt <= MAX_TECHNICAL_RETRIES + 1; attempt++) {
            try {
                return planGenerator.generate(input, eventSink);
            } catch (ModelCallException exception) {
                last = exception;
                if (!exception.retryable() || attempt > MAX_TECHNICAL_RETRIES) throw exception;
                retrySleeper.sleep(RETRY_BACKOFF_MILLIS);
            }
        }
        throw last;
    }

    private String hardFailureFingerprint(List<ConstraintCheckResult> checks) {
        return checks.stream()
                .filter(check -> check.severity() == ConstraintSeverity.HARD && !check.passed())
                .sorted(Comparator.comparing(ConstraintCheckResult::code))
                .map(check -> check.code() + "|" + check.evidence().stream().sorted().collect(Collectors.joining("|")))
                .collect(Collectors.joining("||"));
    }

    private PlanningResult success(RoundSnapshot selected, List<RoundSnapshot> snapshots) {
        return result(selected, PlanningStatus.COMPLETED, TerminalState.SUCCESS,
                "契约层与 HARD 交付层验收通过", null, snapshots);
    }

    private PlanningResult guarded(RoundSnapshot selected, List<RoundSnapshot> snapshots, StopReport report) {
        String prefix = report.guardCode().equals("G4_MAX_ROUNDS")
                ? "已达到最大轮次 " + snapshots.size() : report.guardCode() + "：" + report.reason();
        String reason = prefix + "；验收仍未通过，返回可用行程中问题最少的第 "
                + selected.round() + " 轮（" + selected.problems().size() + " 个未解决问题）";
        return result(selected, PlanningStatus.MAX_ROUNDS, TerminalState.GUARDED, reason, report, snapshots);
    }

    private PlanningResult guardedWithoutCandidate(PlanningGraphState state, StopReport report) {
        return new PlanningResult(null, "", "", 0, PlanningStatus.MAX_ROUNDS,
                report.reason(), 0, state.facts().requiredFailures(), List.of(), List.of(),
                state.historySink().snapshot(), TerminalState.GUARDED, report);
    }

    private PlanningResult preflightStopped(PlanningPreflightResult preflightResult) {
        StopReport report = preflightResult.stopReport();
        return new PlanningResult(null, "", "", 0, PlanningStatus.MAX_ROUNDS,
                report.reason(), 0, List.of(report.reason()), List.of(), List.of(), List.of(),
                preflightResult.terminalState(), report);
    }

    private PlanningResult cancelled(RoundSnapshot selected, List<RoundSnapshot> snapshots) {
        StopReport report = new StopReport("G0_CANCELLED", "收到取消信号",
                "已完成 " + snapshots.size() + " 轮；下一轮未启动", "保留当前最好版本，可稍后重新规划");
        if (selected == null) {
            return new PlanningResult(null, "", "", 0, PlanningStatus.MAX_ROUNDS, report.reason(), 0,
                    List.of(), List.of(), List.of(), List.of(), TerminalState.CANCELLED, report);
        }
        return result(selected, PlanningStatus.MAX_ROUNDS, TerminalState.CANCELLED,
                report.reason() + "；返回当前最好版本", report, snapshots);
    }

    private PlanningResult result(RoundSnapshot selected, PlanningStatus status, TerminalState terminalState,
                                  String reason, StopReport stopReport, List<RoundSnapshot> snapshots) {
        long elapsed = snapshots.stream().mapToLong(RoundSnapshot::roundElapsedMs).sum();
        List<PlanningEvent> events = snapshots.stream().flatMap(snapshot -> snapshot.events().stream()).toList();
        return new PlanningResult(selected.tripPlan(), selected.renderedMarkdown(), selected.model(), elapsed, status,
                reason, snapshots.size(), selected.problems(), selected.constraintResults(), snapshots, events,
                terminalState, stopReport);
    }

    private boolean isBetter(RoundSnapshot candidate, RoundSnapshot currentBest) {
        if (currentBest == null) return true;
        if (candidate.tripPlan() != null && currentBest.tripPlan() == null) return true;
        if (candidate.tripPlan() == null && currentBest.tripPlan() != null) return false;
        return candidate.problems().size() <= currentBest.problems().size();
    }

    private void validate(PlanRequest request) {
        if (request == null) throw new IllegalArgumentException("规划请求不能为空");
        requireText(request.origin(), "出发地不能为空");
        requireText(request.destination(), "目的地不能为空");
        if (request.startDate() == null) throw new IllegalArgumentException("开始日期不能为空");
        if (request.days() < 1 || request.days() > 7) throw new IllegalArgumentException("天数必须在 1 到 7 之间");
        requirePositive(request.budget(), "预算必须大于 0");
        if (request.maxNightlyPrice() == null || request.maxNightlyPrice().signum() < 0)
            throw new IllegalArgumentException("酒店每晚限价必须大于等于 0");
        if (request.maxRounds() < 1 || request.maxRounds() > MAX_ALLOWED_ROUNDS)
            throw new IllegalArgumentException("最大轮次必须在 1 到 " + MAX_ALLOWED_ROUNDS + " 之间");
    }

    private void requireText(String value, String message) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
    }

    private void requirePositive(BigDecimal value, String message) {
        if (value == null || value.signum() <= 0) throw new IllegalArgumentException(message);
    }
}
