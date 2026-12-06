package com.looptrip;

@FunctionalInterface
public interface PlanningEventSink {
    void emit(PlanningEvent event);
}
