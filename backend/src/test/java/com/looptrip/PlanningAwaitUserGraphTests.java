package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import java.util.concurrent.ScheduledExecutorService;

class PlanningAwaitUserGraphTests {

    @Test
    void firstPassInterruptsThenSatisfactionEndsWithoutGenerationOrFactQueries() {
        CountingQueries queries = new CountingQueries();
        AtomicInteger generations = new AtomicInteger();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            TravelPlanningEngine engine = engine((input, sink) -> {
                generations.incrementAndGet();
                return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "scripted", 1, List.of());
            }, queries, tools);

            PlanningEngineExecution waiting = engine.planUntilInterrupt(request(), PlanningSeed.empty(), event -> { });
            assertThat(waiting.awaitingUser()).isTrue();
            assertThat(waiting.currentNode()).isEqualTo(TravelPlanningEngine.AWAIT_USER_NODE);
            assertThat(waiting.result().status()).isEqualTo(PlanningStatus.AWAITING_USER);

            PlanningEngineExecution completed = engine.resume(waiting.checkpointState(), waiting.currentNode(),
                    new PlanningUserIntent(PlanningResumeAction.SATISFIED, null,
                            new PlanningRequestDiff(Map.of()), List.of()), event -> { });

            assertThat(completed.awaitingUser()).isFalse();
            assertThat(completed.result().terminalState()).isEqualTo(TerminalState.SUCCESS);
            assertThat(generations).hasValue(1);
            assertThat(queries.totalCalls()).isEqualTo(4);
        } finally {
            tools.shutdownNow();
        }
    }

    @Test
    void smallRevisionReusesFactsAndKeepsMachineRoundsSeparateFromUserRevisions() {
        CountingQueries queries = new CountingQueries();
        List<PlanGenerationInput> inputs = new ArrayList<>();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            TravelPlanningEngine engine = engine((input, sink) -> {
                inputs.add(input);
                return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "scripted", 1, List.of());
            }, queries, tools);
            PlanningEngineExecution first = engine.planUntilInterrupt(request(), PlanningSeed.empty(), event -> { });
            PlanRequest revised = new PlanRequest(request().origin(), request().destination(), request().startDate(),
                    request().days(), new BigDecimal("6000"), request().preferences(),
                    request().maxNightlyPrice(), request().maxRounds(), request().mustVisit());
            PlanningUserIntent intent = new PlanningUserIntent(PlanningResumeAction.REVISE, revised,
                    new PlanningRequestDiff(Map.of("budget",
                            new PlanningRequestDiff.Change(request().budget(), revised.budget()))),
                    List.of("用户修改 budget：5000 → 6000"));

            PlanningEngineExecution second = engine.resume(first.checkpointState(), first.currentNode(), intent,
                    event -> { });

            assertThat(second.awaitingUser()).isTrue();
            assertThat(inputs).hasSize(2);
            assertThat(inputs.get(1).round()).isEqualTo(2);
            assertThat(inputs.get(1).previousPlan()).isEqualTo(inputs.get(0).previousPlan() == null
                    ? Chapter4ScriptedPlanningPolicy.COMPLETE : inputs.get(0).previousPlan());
            assertThat(inputs.get(1).previousProblems()).containsExactly("用户修改 budget：5000 → 6000");
            assertThat(inputs.get(1).planningFacts()).isEqualTo(inputs.get(0).planningFacts());
            assertThat(queries.totalCalls()).isEqualTo(4);
            assertThat(second.checkpointState().snapshots()).hasSize(2);
            assertThat(second.checkpointState().userRevisionCount()).isEqualTo(1);
        } finally {
            tools.shutdownNow();
        }
    }

    @Test
    void changedFactIdentityIsRejectedDefensively() {
        CountingQueries queries = new CountingQueries();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            TravelPlanningEngine engine = engine((input, sink) -> new GeneratedPlan(
                    Chapter4ScriptedPlanningPolicy.COMPLETE, "scripted", 1, List.of()), queries, tools);
            PlanningEngineExecution first = engine.planUntilInterrupt(request(), PlanningSeed.empty(), event -> { });
            PlanRequest changed = new PlanRequest(request().origin(), "南京", request().startDate(), request().days(),
                    request().budget(), request().preferences(), request().maxNightlyPrice(),
                    request().maxRounds(), request().mustVisit());
            PlanningUserIntent intent = new PlanningUserIntent(PlanningResumeAction.REVISE, changed,
                    new PlanningRequestDiff(Map.of()), List.of("换目的地"));

            assertThatThrownBy(() -> engine.resume(first.checkpointState(), first.currentNode(), intent, event -> { }))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("不能复用旧事实");
            assertThat(queries.totalCalls()).isEqualTo(4);
        } finally {
            tools.shutdownNow();
        }
    }

    @Test
    void snapshotCodecRejectsUnknownSchemaAndPublicSnapshotLeaksNoGraphInternals() throws Exception {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        PlanningGraphSnapshotCodec codec = new PlanningGraphSnapshotCodec(mapper);
        PlanningGraphSnapshot unknown = new PlanningGraphSnapshot(99, "awaitUser", mapper.createObjectNode());
        assertThatThrownBy(() -> codec.decode(unknown))
                .isInstanceOf(UnsupportedPlanningSnapshotVersionException.class)
                .hasMessageContaining("schemaVersion=99");

        PlanningSession session = new PlanningSession("safe", request(), Clock.systemUTC().instant());
        session.awaiting(new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, "allowed plan", "scripted", 1,
                        PlanningStatus.AWAITING_USER, "waiting", 1, List.of(), List.of(), List.of(), List.of(),
                        null, null),
                new PlanningGraphSnapshot(1, "awaitUser", mapper.createObjectNode().put("secret", "raw-tool-data")));
        String publicJson = mapper.writeValueAsString(session.snapshot());
        assertThat(publicJson).doesNotContain("schemaVersion", "currentNode", "graphState", "raw-tool-data",
                "planningFacts");
        assertThat(publicJson).contains("allowed plan", "AWAITING_USER");
    }

    @Test
    void serviceRestartRestoresCheckpointAndSatisfactionDoesNotRequeryFacts(
            @TempDir java.nio.file.Path directory) {
        CountingQueries queries = new CountingQueries();
        AtomicInteger generations = new AtomicInteger();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            TravelPlanningEngine engine = engine((input, sink) -> {
                generations.incrementAndGet();
                return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "scripted", 1, List.of());
            }, queries, tools);
            ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
            PlanningSessionFileRepository repository = new PlanningSessionFileRepository(mapper, directory.toString());
            PlanningSessionService firstProcess = service(engine, repository);
            String id = firstProcess.start(request());
            assertThat(firstProcess.snapshot(id).state()).isEqualTo(PlanningSessionState.AWAITING_USER);

            PlanningSessionService restarted = service(engine,
                    new PlanningSessionFileRepository(mapper, directory.toString()));
            PlanningResumeResponse rejected = restarted.resume(id,
                    new PlanningResumeRequest(PlanningResumeAction.REVISE,
                            new RevisionRequest(null, "南京", null, null, null, null, null, null, null)));
            assertThat(rejected.accepted()).isFalse();
            assertThat(rejected.restartRequired()).isTrue();
            assertThat(restarted.snapshot(id).state()).isEqualTo(PlanningSessionState.AWAITING_USER);
            PlanningResumeResponse response = restarted.resume(id,
                    new PlanningResumeRequest(PlanningResumeAction.SATISFIED, null));

            assertThat(response.accepted()).isTrue();
            assertThat(restarted.snapshot(id).state()).isEqualTo(PlanningSessionState.CLOSED);
            assertThat(restarted.snapshot(id).terminalState()).isEqualTo(TerminalState.SUCCESS);
            assertThat(generations).hasValue(1);
            assertThat(queries.totalCalls()).isEqualTo(4);
        } finally {
            tools.shutdownNow();
        }
    }

    @Test
    void sessionResumeExplicitlyRejectsUnknownCheckpointSchema(
            @TempDir java.nio.file.Path directory) {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        PlanningSessionFileRepository repository = new PlanningSessionFileRepository(mapper, directory.toString());
        PlanningSession session = new PlanningSession("unknown-schema", request(), Clock.systemUTC().instant());
        session.awaiting(new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, "# waiting", "model", 1,
                        PlanningStatus.AWAITING_USER, "waiting", 1, List.of(), List.of(), List.of(), List.of(),
                        null, null),
                new PlanningGraphSnapshot(77, "awaitUser", mapper.createObjectNode()));
        repository.save(session);
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        PlanningSessionService service = service(engine,
                new PlanningSessionFileRepository(mapper, directory.toString()));

        PlanningResumeResponse response = service.resume("unknown-schema",
                new PlanningResumeRequest(PlanningResumeAction.SATISFIED, null));

        assertThat(response.accepted()).isFalse();
        assertThat(response.reason()).contains("schemaVersion=77");
        assertThat(service.snapshot("unknown-schema").state()).isEqualTo(PlanningSessionState.AWAITING_USER);
        verifyNoInteractions(engine);
    }

    private PlanningSessionService service(TravelPlanningEngine engine,
                                           PlanningSessionFileRepository repository) {
        return new PlanningSessionService(engine, new PlanningEventSanitizer(), Runnable::run,
                mock(ScheduledExecutorService.class), Duration.ofSeconds(15), repository,
                new RevisionPolicy(), new SessionProperties(), Clock.systemUTC());
    }

    private TravelPlanningEngine engine(PlanGenerator generator, PlanningFactQueries queries, ExecutorService tools) {
        PlanningFactProperties factProperties = new PlanningFactProperties();
        factProperties.setNodeTimeout(Duration.ofSeconds(1));
        factProperties.setGroupTimeout(Duration.ofSeconds(2));
        PlanningProperties properties = new PlanningProperties();
        properties.setMaxTokens(100_000);
        properties.setMaxDuration(Duration.ofMinutes(5));
        return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(),
                new TripPlanConstraintReview(List.of()), ignored -> PlanningPreflightResult.proceed(),
                new PlanningGuardrails(properties), new EstimatedTokenCounter(new ObjectMapper().findAndRegisterModules()),
                Clock.systemUTC(), new RetrySleeper(), (ignored, round) -> false, queries, factProperties, tools);
    }

    private PlanRequest request() {
        TripPlan fixture = Chapter4ScriptedPlanningPolicy.COMPLETE;
        return new PlanRequest(fixture.origin(), fixture.destination(), fixture.startDate(), fixture.days(),
                new BigDecimal("5000"), "文化", new BigDecimal("600"), 3, List.of());
    }

    private static final class CountingQueries implements PlanningFactQueries {
        private final AtomicInteger calls = new AtomicInteger();
        @Override public List<FlightFact> flights(PlanRequest request) {
            calls.incrementAndGet();
            return List.of(new FlightFact("F1", request.origin(), request.destination(),
                    OffsetDateTime.parse("2026-10-01T08:00:00+08:00"),
                    OffsetDateTime.parse("2026-10-01T10:00:00+08:00"), BigDecimal.TEN));
        }
        @Override public List<HotelFact> hotels(PlanRequest request) {
            calls.incrementAndGet();
            return List.of(new HotelFact("H1", request.destination(), "中心", BigDecimal.TEN,
                    new BigDecimal("4.8")));
        }
        @Override public List<AttractionFact> attractions(PlanRequest request) {
            calls.incrementAndGet();
            return List.of(new AttractionFact("A1", "A1", List.of(), request.destination(), "中心",
                    BigDecimal.ZERO, "09:00-17:00", List.of(), BigDecimal.ONE));
        }
        @Override public List<WeatherFact> weather(PlanRequest request) {
            calls.incrementAndGet();
            return java.util.stream.IntStream.range(0, request.days())
                    .mapToObj(day -> new WeatherFact(request.destination(), request.startDate().plusDays(day),
                            "sunny", 18, 25, 10)).toList();
        }
        int totalCalls() { return calls.get(); }
    }
}
