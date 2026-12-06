package com.looptrip;

import java.util.List;

record PlanningGraphCheckpointState(PlanRequest request, PlanningSeed seed,
                                    List<RoundSnapshot> snapshots,
                                    List<PlanningRoundLedgerEntry> ledgerEntries,
                                    Integer bestRound, boolean acceptedCandidate,
                                    PlanningFacts facts, int userRevisionCount,
                                    List<String> userFeedback, PlanningResult result) {
    PlanningGraphCheckpointState {
        snapshots = snapshots == null ? List.of() : List.copyOf(snapshots);
        ledgerEntries = ledgerEntries == null ? List.of() : List.copyOf(ledgerEntries);
        userFeedback = userFeedback == null ? List.of() : List.copyOf(userFeedback);
    }
}
