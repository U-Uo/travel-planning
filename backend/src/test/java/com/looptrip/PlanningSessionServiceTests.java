package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;

import org.junit.jupiter.api.Test;

class PlanningSessionServiceTests {
    @Test
    void storesCompletedResultAndSafeTimeline() {
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        PlanningResult result = new PlanningResult(null, "# 行程", "deepseek-flash", 10,
                PlanningStatus.COMPLETED, "完成", 1, List.of(), List.of(), List.of(), List.of());
        when(engine.plan(any(), any(PlanningEventSink.class))).thenAnswer(invocation -> {
            PlanningEventSink sink = invocation.getArgument(1);
            sink.emit(new PlanningEvent(0, PlanningEventType.PREFLIGHT_PASSED, "预检通过"));
            return result;
        });
        PlanningSessionService service = new PlanningSessionService(engine, new PlanningEventSanitizer(),
                Runnable::run, mock(ScheduledExecutorService.class), Duration.ofSeconds(15));
        PlanRequest request = new PlanRequest("北京", "杭州", LocalDate.of(2026, 10, 1),
                3, java.math.BigDecimal.valueOf(5000), "", java.math.BigDecimal.valueOf(600), 3, List.of());

        String id = service.start(request);
        PlanningSessionSnapshot snapshot = service.snapshot(id);

        assertThat(snapshot.state()).isEqualTo(PlanningSessionState.CLOSED);
        assertThat(snapshot.result()).isSameAs(result);
        assertThat(snapshot.events()).extracting(PlanningStreamEvent::type)
                .containsExactly(PlanningEventType.PREFLIGHT_PASSED, PlanningEventType.PLANNING_FINISHED);
    }
}
