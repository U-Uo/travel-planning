package com.looptrip;

import java.util.List;

final class PlanningLedger {
    private final List<PlanningRoundLedgerEntry> entries;

    PlanningLedger() {
        this(List.of());
    }

    static PlanningLedger from(List<PlanningRoundLedgerEntry> entries) {
        return new PlanningLedger(entries == null ? List.of() : entries);
    }

    private PlanningLedger(List<PlanningRoundLedgerEntry> entries) {
        this.entries = List.copyOf(entries);
    }

    PlanningLedger recordAfterRound(PlanningRoundLedgerEntry entry) {
        List<PlanningRoundLedgerEntry> updated = new java.util.ArrayList<>(entries);
        updated.add(entry);
        return new PlanningLedger(updated);
    }

    PlanningLedgerSnapshot snapshot() { return new PlanningLedgerSnapshot(entries); }
}
