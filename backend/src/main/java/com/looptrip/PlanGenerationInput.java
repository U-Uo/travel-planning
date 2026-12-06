package com.looptrip;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonIgnore;

public record PlanGenerationInput(PlanRequest originalRequest, int round, TripPlan previousPlan,
                                  List<String> previousProblems, @JsonIgnore PlanningFacts planningFacts) {
    public PlanGenerationInput {
        previousProblems = List.copyOf(previousProblems);
        planningFacts = planningFacts == null ? PlanningFacts.absent() : planningFacts;
    }

    public PlanGenerationInput(PlanRequest originalRequest, int round, TripPlan previousPlan,
                               List<String> previousProblems) {
        this(originalRequest, round, previousPlan, previousProblems, PlanningFacts.absent());
    }

    public boolean revision() {
        return previousPlan != null || !previousProblems.isEmpty();
    }
}
