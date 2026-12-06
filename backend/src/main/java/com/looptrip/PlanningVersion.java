package com.looptrip;

public record PlanningVersion(int version, PlanningRequestDiff requestDiff, TerminalState terminalState,
                              int rounds, long estimatedTokens, PlanRequest request, PlanningResult result) {
}
