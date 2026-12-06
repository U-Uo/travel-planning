package com.looptrip;

import java.util.ArrayList;
import java.util.List;

final class Chapter7ScriptedGenerator implements PlanGenerator {
    private final List<PlanGenerationInput> calls = new ArrayList<>();

    @Override
    public GeneratedPlan generate(PlanGenerationInput input, EventSink eventSink) {
        calls.add(input);
        TripPlan plan = input.previousPlan() == null && input.round() == 1
                ? Chapter4ScriptedPlanningPolicy.INCOMPLETE
                : Chapter4ScriptedPlanningPolicy.COMPLETE;
        return new GeneratedPlan(plan, "chapter7-scripted", 25, List.of());
    }

    int callCount() { return calls.size(); }
    List<PlanGenerationInput> calls() { return List.copyOf(calls); }
}
