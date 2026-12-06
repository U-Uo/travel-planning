package com.looptrip;

public interface PlanGenerator {
    GeneratedPlan generate(PlanGenerationInput input, EventSink eventSink);
}
