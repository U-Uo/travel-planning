package com.looptrip;

import java.util.List;

record PlanningUserIntent(PlanningResumeAction action, PlanRequest revisedRequest,
                          PlanningRequestDiff diff, List<String> feedback) {
    PlanningUserIntent {
        feedback = feedback == null ? List.of() : List.copyOf(feedback);
    }

    static PlanningUserIntent none() {
        return new PlanningUserIntent(null, null, new PlanningRequestDiff(java.util.Map.of()), List.of());
    }

    boolean present() { return action != null; }
}
