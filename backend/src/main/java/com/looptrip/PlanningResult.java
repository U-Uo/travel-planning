package com.looptrip;

import java.util.List;

public record PlanningResult(TripPlan tripPlan, String answer, String model, long elapsedMs, PlanningStatus status,
                             String reason, int roundsUsed, List<String> problems,
                             List<ConstraintCheckResult> constraintChecks,
                             List<RoundSnapshot> roundSnapshots, List<PlanningEvent> events,
                             TerminalState terminalState, StopReport stopReport) {
    public PlanningResult {
        problems = List.copyOf(problems);
        constraintChecks = List.copyOf(constraintChecks);
        roundSnapshots = List.copyOf(roundSnapshots);
        events = List.copyOf(events);
    }

    public PlanningResult(TripPlan tripPlan, String answer, String model, long elapsedMs, PlanningStatus status,
                          String reason, int roundsUsed, List<String> problems,
                          List<ConstraintCheckResult> constraintChecks,
                          List<RoundSnapshot> roundSnapshots, List<PlanningEvent> events) {
        this(tripPlan, answer, model, elapsedMs, status, reason, roundsUsed, problems, constraintChecks,
                roundSnapshots, events, status == PlanningStatus.COMPLETED ? TerminalState.SUCCESS : TerminalState.GUARDED, null);
    }
}
