package com.looptrip;

import java.util.List;

public record PlanningLedgerSnapshot(List<PlanningRoundLedgerEntry> rounds) {
    public PlanningLedgerSnapshot { rounds = List.copyOf(rounds); }
    public long usedEstimatedTokens() { return rounds.stream().mapToLong(PlanningRoundLedgerEntry::estimatedTokens).sum(); }
    public long usedMillis() { return rounds.stream().mapToLong(PlanningRoundLedgerEntry::elapsedMillis).sum(); }
    public PlanningRoundLedgerEntry latest() { return rounds.isEmpty() ? null : rounds.get(rounds.size() - 1); }
}
