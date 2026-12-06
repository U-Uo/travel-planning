package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class PlanningSessionInteractionTests {
    @Test
    void runningCancellationFinishesCurrentRoundAndKeepsBestVersion() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        PlanGenerator generator = (input, sink) -> {
            calls.incrementAndGet(); entered.countDown();
            try { release.await(2, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.INCOMPLETE, "model", 1, List.of());
        };
        PlanningSessionService service = service(engine(generator), command -> new Thread(command).start());
        String id = service.start(request());
        assertThat(PlanningSessionContext.currentSessionId()).isNull();
        assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();

        CancelPlanningResponse cancellation = service.cancel(id);
        assertThat(cancellation.message()).contains("正在收尾");
        release.countDown();
        awaitClosed(service, id);

        PlanningSessionSnapshot snapshot = service.snapshot(id);
        assertThat(calls).hasValue(1);
        assertThat(snapshot.result().terminalState()).isEqualTo(TerminalState.CANCELLED);
        assertThat(snapshot.result().tripPlan()).isNotNull();
        assertThat(snapshot.events()).isNotEmpty();
        assertThat(snapshot.events().get(snapshot.events().size() - 1).type())
                .isEqualTo(PlanningEventType.CANCELLED);
        int cancelledAt = java.util.stream.IntStream.range(0, snapshot.events().size())
                .filter(index -> snapshot.events().get(index).type() == PlanningEventType.CANCELLED)
                .findFirst().orElseThrow();
        assertThat(snapshot.events().subList(cancelledAt + 1, snapshot.events().size()))
                .noneMatch(event -> event.type() == PlanningEventType.ROUND_STARTED);
    }

    @Test
    void cancellationBeforeFirstRoundCallsNoGeneratorAndIsIdempotent() {
        QueueExecutor executor = new QueueExecutor();
        AtomicInteger calls = new AtomicInteger();
        PlanningSessionService service = service(engine((input, sink) -> {
            calls.incrementAndGet(); throw new AssertionError();
        }), executor);
        String id = service.start(request());
        assertThat(service.cancel(id).accepted()).isTrue();
        assertThat(service.cancel(id).accepted()).isTrue();
        executor.runNext();

        PlanningSessionSnapshot snapshot = service.snapshot(id);
        assertThat(calls).hasValue(0);
        assertThat(snapshot.result().terminalState()).isEqualTo(TerminalState.CANCELLED);
        assertThat(snapshot.versions()).singleElement().satisfies(version -> assertThat(version.answer()).isEmpty());
    }

    @Test
    void rejectedRevisionAndRollbackNeverCallEngine() {
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        PlanningResult first = result("# v1");
        PlanningResult second = result("# v2");
        when(engine.plan(any(), any(PlanningEventSink.class))).thenReturn(first);
        when(engine.plan(any(), any(PlanningSeed.class), any(PlanningEventSink.class))).thenReturn(second);
        PlanningSessionService service = service(engine, Runnable::run);
        String id = service.start(request());

        clearInvocations(engine);
        RevisionPlanningResponse rejected = service.revise(id, new RevisionRequest(null, null, null, null,
                null, null, null, null, List.of()));
        assertThat(rejected.accepted()).isFalse();
        assertThat(rejected.reason()).contains("不能删除");
        verifyNoInteractions(engine);

        RevisionPlanningResponse accepted = service.revise(id, new RevisionRequest(null, null, null, null,
                new BigDecimal("6000"), null, null, null, List.of("灵隐寺")));
        assertThat(accepted.accepted()).isTrue();
        assertThat(PlanningSessionContext.currentSessionId()).isNull();
        clearInvocations(engine);
        RollbackPlanningResponse rollback = service.rollback(id, 1);
        assertThat(rollback.accepted()).isTrue();
        assertThat(service.snapshot(id).result().answer()).isEqualTo("# v1");
        verifyNoInteractions(engine);
    }

    @Test
    void revisionClearsPreviousTerminalStateWhileKeepingBestVersion() {
        QueueExecutor executor = new QueueExecutor();
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        when(engine.plan(any(), any(PlanningEventSink.class))).thenReturn(result("# v1"));
        when(engine.plan(any(), any(PlanningSeed.class), any(PlanningEventSink.class)))
                .thenReturn(result("# v2"));
        PlanningSessionService service = service(engine, executor);
        String id = service.start(request());
        executor.runNext();
        assertThat(service.snapshot(id).terminalState()).isEqualTo(TerminalState.SUCCESS);

        RevisionPlanningResponse revision = service.revise(id,
                new RevisionRequest(null, null, null, null, new BigDecimal("6000"),
                        null, null, null, List.of("灵隐寺")));

        PlanningSessionSnapshot running = service.snapshot(id);
        assertThat(revision.accepted()).isTrue();
        assertThat(running.state()).isEqualTo(PlanningSessionState.REVISING);
        assertThat(running.terminalState()).isNull();
        assertThat(running.activeVersion()).isEqualTo(1);
        assertThat(running.result().answer()).isEqualTo("# v1");
        executor.runNext();
        assertThat(service.snapshot(id).terminalState()).isEqualTo(TerminalState.SUCCESS);
    }

    private PlanningSessionService service(TravelPlanningEngine engine, Executor executor) {
        return new PlanningSessionService(engine, new PlanningEventSanitizer(), executor,
                mock(ScheduledExecutorService.class), java.time.Duration.ofSeconds(15));
    }

    private TravelPlanningEngine engine(PlanGenerator generator) {
        PlanningProperties properties = new PlanningProperties();
        properties.setMaxTokens(100_000); properties.setMaxDuration(java.time.Duration.ofMinutes(5));
        return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(),
                new TripPlanConstraintReview(List.of()), request -> PlanningPreflightResult.proceed(),
                new PlanningGuardrails(properties), new EstimatedTokenCounter(new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules()),
                java.time.Clock.systemUTC(), new RetrySleeper(), new SessionCancellationSignal());
    }

    private PlanningResult result(String answer) {
        return new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, answer, "model", 1,
                PlanningStatus.COMPLETED, "完成", 1, List.of(), List.of(), List.of(), List.of());
    }

    private PlanRequest request() {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化", new BigDecimal("600"), 3, List.of("灵隐寺"));
    }

    private void awaitClosed(PlanningSessionService service, String id) throws InterruptedException {
        for (int i = 0; i < 100 && service.snapshot(id).state() != PlanningSessionState.CLOSED; i++) Thread.sleep(10);
        assertThat(service.snapshot(id).state()).isEqualTo(PlanningSessionState.CLOSED);
    }

    private static final class QueueExecutor implements Executor {
        private final Queue<Runnable> tasks = new ArrayDeque<>();
        @Override public void execute(Runnable command) { tasks.add(command); }
        void runNext() { tasks.remove().run(); }
    }
}
