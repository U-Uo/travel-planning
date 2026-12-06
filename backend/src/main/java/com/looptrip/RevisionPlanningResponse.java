package com.looptrip;

public record RevisionPlanningResponse(String sessionId, boolean accepted, String reason, String suggestion,
                                       Integer version, PlanningSessionState state) {
}
