package com.looptrip;

import java.time.Instant;
import java.util.List;

record PlanningSessionPersistence(String id, String userId, Instant createdAt, Instant updatedAt,
                                  PlanningSessionState state, TerminalState terminalState,
                                  PlanRequest currentRequest, List<PlanningStreamEvent> events,
                                  List<PlanningVersion> versions, int activeVersion,
                                  PlanningResult result, ApiExceptionHandler.ApiError error,
                                  boolean cancellationRequested, PlanningIntent pendingIntent,
                                  List<PlanningConversationTurn> conversationHistory,
                                  PlanningGraphSnapshot graphSnapshot) {
    PlanningSession toSession() {
        boolean interruptedByRestart = state == PlanningSessionState.RUNNING
                || state == PlanningSessionState.REVISING;
        PlanningSessionState restoredState = interruptedByRestart ? PlanningSessionState.CLOSED : state;
        TerminalState restoredTerminal = interruptedByRestart ? TerminalState.CANCELLED : terminalState;
        return new PlanningSession(id, userId, createdAt, updatedAt, restoredState, restoredTerminal, currentRequest,
                events, versions, activeVersion, result, error, cancellationRequested, pendingIntent,
                conversationHistory, graphSnapshot);
    }
}
