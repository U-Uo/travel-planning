package com.looptrip;

import java.util.List;

public record GeneratedPlan(TripPlan tripPlan, String model, long elapsedMs, List<String> generationProblems) {
    public GeneratedPlan {
        generationProblems = List.copyOf(generationProblems);
    }
}
