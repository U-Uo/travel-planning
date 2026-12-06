package com.looptrip;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record PlanningEvent(int round, PlanningEventType type, String message,
                            @JsonIgnore Map<String, Object> details) {
    public PlanningEvent {
        details = details == null ? Map.of() : Map.copyOf(details);
    }

    public PlanningEvent(int round, PlanningEventType type, String message) {
        this(round, type, message, Map.of());
    }
}
