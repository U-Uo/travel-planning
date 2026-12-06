package com.looptrip;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CompositePlanningEventSink implements EventSink {
    private static final Logger log = LoggerFactory.getLogger(CompositePlanningEventSink.class);
    private final List<PlanningEventSink> delegates;

    public CompositePlanningEventSink(PlanningEventSink... delegates) {
        this.delegates = List.of(delegates);
    }

    @Override
    public void emit(PlanningEvent event) {
        for (PlanningEventSink delegate : delegates) {
            try {
                delegate.emit(event);
            } catch (RuntimeException exception) {
                log.warn("planning event delegate failed type={} round={}", event.type(), event.round());
            }
        }
    }
}
