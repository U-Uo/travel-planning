package com.looptrip;

import java.util.List;

public record PlanningSessionSnapshot(String sessionId, PlanningSessionState state, TerminalState terminalState,
                                      List<PlanningStreamEvent> events, PlanningResult result,
                                      ApiExceptionHandler.ApiError error, Integer activeVersion,
                                      List<VersionSummary> versions,
                                      List<PlanningConversationTurn> conversationHistory) {
    public PlanningSessionSnapshot {
        events = List.copyOf(events);
        versions = versions == null ? List.of() : List.copyOf(versions);
        conversationHistory = conversationHistory == null ? List.of() : List.copyOf(conversationHistory);
    }

    public PlanningSessionSnapshot(String sessionId, PlanningSessionState state,
                                   List<PlanningStreamEvent> events, PlanningResult result,
                                   ApiExceptionHandler.ApiError error) {
        this(sessionId, state, result == null ? null : result.terminalState(), events, result, error,
                null, List.of(), List.of());
    }
}
