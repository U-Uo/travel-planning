package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class CompositePlanningEventSinkTests {
    @Test
    void brokenPushChannelDoesNotInterruptMemoryJournal() {
        List<PlanningEvent> recorded = new ArrayList<>();
        CompositePlanningEventSink sink = new CompositePlanningEventSink(
                recorded::add, event -> { throw new IllegalStateException("browser closed"); });
        PlanningEvent event = new PlanningEvent(1, PlanningEventType.ROUND_STARTED, "开始");

        sink.emit(event);

        assertThat(recorded).containsExactly(event);
    }
}
