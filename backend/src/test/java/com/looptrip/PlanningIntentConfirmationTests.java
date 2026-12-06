package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class PlanningIntentConfirmationTests {
    @Test
    void budgetRevisionWaitsForConfirmationAndDoesNotRecognizeTwice() {
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        when(engine.plan(any(), any(PlanningEventSink.class))).thenReturn(result("# v1"));
        when(engine.plan(any(), any(PlanningSeed.class), any(PlanningEventSink.class))).thenReturn(result("# v2"));
        AtomicInteger recognitions = new AtomicInteger();
        PlanningIntentRecognizer recognizer = utterance -> {
            recognitions.incrementAndGet();
            return new PlanningIntent(PlanningIntentAction.REVISE_BUDGET,
                    new PlanningIntentSlots(new BigDecimal("6000"), null, List.of(), null, null, null, null),
                    "把预算调整到 6000 元");
        };
        PlanningSessionService sessions = service(engine, recognizer, Runnable::run);
        String id = sessions.start(request());
        clearInvocations(engine);

        PlanningChatResponse pending = sessions.chat(id, new PlanningChatRequest("预算改成6000", false));
        assertThat(pending.decision()).isEqualTo(PlanningIntentGateDecisionType.AWAITING_CONFIRMATION);
        assertThat(pending.text()).contains("5000", "6000");
        verifyNoInteractions(engine);

        PlanningChatResponse confirmed = sessions.chat(id, new PlanningChatRequest("这段不会重新识别", true));
        assertThat(confirmed.decision()).isEqualTo(PlanningIntentGateDecisionType.DIRECT_EXECUTION);
        assertThat(recognitions).hasValue(1);
        verify(engine).plan(any(), any(PlanningSeed.class), any(PlanningEventSink.class));
    }

    @Test
    void cancelWaitsForConfirmationBeforeSettingSignal() {
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        AtomicInteger recognitions = new AtomicInteger();
        PlanningIntentRecognizer recognizer = utterance -> {
            recognitions.incrementAndGet();
            return new PlanningIntent(PlanningIntentAction.CANCEL,
                    PlanningIntentSlots.empty(), "取消当前规划");
        };
        QueueExecutor executor = new QueueExecutor();
        PlanningSessionService sessions = service(engine, recognizer, executor);
        String id = sessions.start(request());

        assertThat(sessions.chat(id, new PlanningChatRequest("取消", false)).decision())
                .isEqualTo(PlanningIntentGateDecisionType.AWAITING_CONFIRMATION);
        assertThat(sessions.isCancellationRequested(id)).isFalse();
        sessions.chat(id, new PlanningChatRequest("", true));
        assertThat(sessions.isCancellationRequested(id)).isTrue();
        assertThat(recognitions).hasValue(1);
        verifyNoInteractions(engine);
    }

    @Test
    void rollbackExecutesDirectlyAndNeverCallsEngine() {
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        when(engine.plan(any(), any(PlanningEventSink.class))).thenReturn(result("# v1"));
        when(engine.plan(any(), any(PlanningSeed.class), any(PlanningEventSink.class))).thenReturn(result("# v2"));
        PlanningIntentRecognizer recognizer = utterance -> new PlanningIntent(PlanningIntentAction.ROLLBACK,
                PlanningIntentSlots.empty(), "回到上一版");
        PlanningSessionService sessions = service(engine, recognizer, Runnable::run);
        String id = sessions.start(request());
        sessions.revise(id, new RevisionRequest(null, null, null, null,
                new BigDecimal("6000"), null, null, null, null));
        clearInvocations(engine);

        PlanningChatResponse response = sessions.chat(id, new PlanningChatRequest("还是上一版好", false));
        assertThat(response.decision()).isEqualTo(PlanningIntentGateDecisionType.DIRECT_EXECUTION);
        assertThat(sessions.snapshot(id).activeVersion()).isEqualTo(1);
        verifyNoInteractions(engine);
    }

    private PlanningSessionService service(TravelPlanningEngine engine,
                                           PlanningIntentRecognizer recognizer, Executor executor) {
        return new PlanningSessionService(engine, new PlanningEventSanitizer(), executor,
                mock(ScheduledExecutorService.class), Duration.ofSeconds(15), null,
                new RevisionPolicy(), new SessionProperties(), Clock.systemUTC(),
                recognizer, new PlanningIntentGate(), (question, request) -> "answer");
    }

    private PlanningResult result(String answer) {
        return new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, answer, "model", 1,
                PlanningStatus.COMPLETED, "完成", 1, List.of(), List.of(), List.of(), List.of());
    }

    private PlanRequest request() {
        return ConstraintCheckFixtures.request(java.time.LocalDate.parse("2026-10-01"), 3, "5000", "600");
    }

    private static final class QueueExecutor implements Executor {
        private final Queue<Runnable> tasks = new ArrayDeque<>();
        @Override public void execute(Runnable command) { tasks.add(command); }
    }
}
