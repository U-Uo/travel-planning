package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class SsePlanningEventSinkTests {
    @Test
    void subscriptionImmediatelySendsFrameSoBrowserCanOpenConnection() throws IOException {
        ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
        when(scheduler.scheduleWithFixedDelay(any(), anyLong(), anyLong(), eq(TimeUnit.MILLISECONDS)))
                .thenReturn(mock(ScheduledFuture.class));
        CapturingEmitter emitter = new CapturingEmitter();
        SsePlanningEventSink sink = new SsePlanningEventSink(new PlanningSession("session-1"),
                new PlanningEventSanitizer(), scheduler, 15_000, () -> emitter);

        sink.subscribe();

        assertThat(emitter.frames).hasSize(1);
    }

    @Test
    void emitPersistsOnlyAllowlistedPublicDetailsAndHeartbeatNeverEntersHistory() {
        ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
        when(scheduler.scheduleWithFixedDelay(any(), anyLong(), anyLong(), eq(TimeUnit.MILLISECONDS)))
                .thenReturn(mock(ScheduledFuture.class));
        PlanningSession session = new PlanningSession("session-redaction");
        SsePlanningEventSink sink = new SsePlanningEventSink(session,
                new PlanningEventSanitizer(), scheduler, 15_000, CapturingEmitter::new);

        sink.emit(new PlanningEvent(2, PlanningEventType.REVIEW_COMPLETED, "review", Map.ofEntries(
                Map.entry("elapsedMs", 123L), Map.entry("model", "deepseek-flash"), Map.entry("passed", false),
                Map.entry("problemsCount", 2), Map.entry("problems", List.of("private problem text")),
                Map.entry("constraintResults", Map.of("C1", "private evidence")),
                Map.entry("apiKey", "sk-secret"), Map.entry("prompt", "private prompt"),
                Map.entry("stackTrace", "private stack"), Map.entry("exceptionClass", "InternalFailure"),
                Map.entry("internalClassName", "com.looptrip.SecretImpl"), Map.entry("unknownField", "private"))));
        sink.subscribe();

        assertThat(session.events()).singleElement().satisfies(event -> {
            assertThat(event.elapsedMs()).isEqualTo(123L);
            assertThat(event.model()).isEqualTo("deepseek-flash");
            assertThat(event.passed()).isFalse();
            assertThat(event.problemsCount()).isEqualTo(2);
            assertThat(event.toString()).doesNotContain("secret", "private", "InternalFailure", "SecretImpl");
        });
        assertThat(session.events()).noneMatch(event -> event.type() == PlanningEventType.HEARTBEAT);
    }

    @Test
    void contextAssemblyDetailsReachStoredSseEvent() {
        ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
        PlanningSession session = new PlanningSession("session-context");
        SsePlanningEventSink sink = new SsePlanningEventSink(session,
                new PlanningEventSanitizer(), scheduler, 15_000, CapturingEmitter::new);
        List<DroppedContextSection> dropped = List.of(
                new DroppedContextSection("USER_PROFILE", "未提供用户画像"));

        sink.emit(new PlanningEvent(1, PlanningEventType.CONTEXT_ASSEMBLED, "context", Map.of(
                "includedSections", List.of("FIXED_INSTRUCTION", "HARD_CONSTRAINTS"),
                "droppedSections", dropped, "estimatedTokens", 800L, "usableBudget", 5100L,
                "prompt", "private")));

        assertThat(session.events()).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(PlanningEventType.CONTEXT_ASSEMBLED);
            assertThat(event.includedSections()).containsExactly("FIXED_INSTRUCTION", "HARD_CONSTRAINTS");
            assertThat(event.droppedSections()).isEqualTo(dropped);
            assertThat(event.estimatedTokens()).isEqualTo(800L);
            assertThat(event.usableBudget()).isEqualTo(5100L);
            assertThat(event.toString()).doesNotContain("private");
        });
    }

    private static final class CapturingEmitter extends SseEmitter {
        private final List<SseEventBuilder> frames = new ArrayList<>();

        @Override
        public void send(SseEventBuilder builder) {
            frames.add(builder);
        }
    }
}
