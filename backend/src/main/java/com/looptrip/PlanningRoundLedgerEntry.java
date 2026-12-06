package com.looptrip;

public record PlanningRoundLedgerEntry(int round, long estimatedTokens, long elapsedMillis,
                                       String unresolvedHardFingerprint) {
}
