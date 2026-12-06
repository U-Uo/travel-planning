package com.looptrip;

public record CancelPlanningResponse(String sessionId, boolean accepted, String message,
                                     PlanningSessionState state, VersionSummary bestVersion) {
}
