package com.looptrip;

public record PlanningResumeResponse(String sessionId, boolean accepted, boolean awaitingUser,
                                     boolean restartRequired, PlanningSessionState state,
                                     String reason, String suggestion, TripPlan plan, String answer) {
}
