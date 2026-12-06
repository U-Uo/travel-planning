package com.looptrip;

import java.util.Map;

public record PlanningRequestDiff(Map<String, Change> changes) {
    public PlanningRequestDiff {
        changes = changes == null ? Map.of() : Map.copyOf(changes);
    }

    public record Change(Object before, Object after) { }
}
