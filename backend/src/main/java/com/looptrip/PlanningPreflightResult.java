package com.looptrip;

public record PlanningPreflightResult(boolean allowed, TerminalState terminalState, StopReport stopReport) {
    public static PlanningPreflightResult proceed() {
        return new PlanningPreflightResult(true, null, null);
    }

    public static PlanningPreflightResult stopped(TerminalState state, StopReport report) {
        return new PlanningPreflightResult(false, state, report);
    }
}
