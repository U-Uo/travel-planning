package com.looptrip;

import java.util.List;

public record PlanningSeed(TripPlan previousPlan, List<String> problems) {
    public PlanningSeed {
        problems = problems == null ? List.of() : List.copyOf(problems);
    }

    public static PlanningSeed empty() {
        return new PlanningSeed(null, List.of());
    }
}
