package com.looptrip;

import java.util.ArrayList;
import java.util.List;

final class Chapter6ScriptedGenerator implements PlanGenerator {
    record Step(TripPlan plan, long elapsedMillis, ModelCallException failure) {
        static Step plan(TripPlan plan, long millis) { return new Step(plan, millis, null); }
        static Step failure(String message, long millis) {
            return new Step(null, millis, new ModelCallException(message, new RuntimeException(message), true));
        }
    }

    private final Chapter6ReplayClock clock;
    private final List<Step> steps;
    private final List<PlanGenerationInput> calls = new ArrayList<>();

    Chapter6ScriptedGenerator(Chapter6ReplayClock clock, Step... steps) {
        this.clock = clock;
        this.steps = List.of(steps);
    }

    @Override
    public GeneratedPlan generate(PlanGenerationInput input, EventSink eventSink) {
        calls.add(input);
        Step step = steps.get(calls.size() - 1);
        clock.advance(step.elapsedMillis());
        if (step.failure() != null) throw step.failure();
        return new GeneratedPlan(step.plan(), "chapter6-scripted", step.elapsedMillis(), List.of());
    }

    int callCount() { return calls.size(); }
    List<PlanGenerationInput> calls() { return List.copyOf(calls); }
}
