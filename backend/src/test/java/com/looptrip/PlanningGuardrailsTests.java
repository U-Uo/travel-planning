package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

class PlanningGuardrailsTests {
    @Test
    void firstRoundAlwaysPassesAndPriorityIsNoProgressThenTokenThenTimeThenRounds() {
        PlanningProperties properties = properties(10_000, 12_000, 2);
        PlanningGuardrails guards = new PlanningGuardrails(properties);
        assertThat(guards.beforeRound(new PlanningLedgerSnapshot(List.of()), 1).allowed()).isTrue();
        PlanningLedgerSnapshot snapshot = new PlanningLedgerSnapshot(List.of(
                new PlanningRoundLedgerEntry(1, 3200, 4000, "C6|缺少灵隐寺"),
                new PlanningRoundLedgerEntry(2, 3200, 4000, "C6|缺少灵隐寺")));
        assertThat(guards.beforeRound(snapshot, 2).stopReport().guardCode()).isEqualTo("G1_NO_PROGRESS");
    }

    @Test
    void changingEvidenceAllowsProgressThenTokenStopsWithCeilingEstimate() {
        PlanningGuardrails guards = new PlanningGuardrails(properties(20_000, 60_000, 2));
        PlanningLedgerSnapshot snapshot = new PlanningLedgerSnapshot(List.of(
                new PlanningRoundLedgerEntry(1, 4500, 1000, "C1|超预算1205"),
                new PlanningRoundLedgerEntry(2, 5200, 1000, "C1|超预算700"),
                new PlanningRoundLedgerEntry(3, 6100, 1000, "C1|超预算320")));
        StopReport report = guards.beforeRound(snapshot, 8).stopReport();
        assertThat(report.guardCode()).isEqualTo("G2_TOKEN_BUDGET");
        assertThat(report.evidence()).contains("15800+7320=23120 > 20000");
    }

    @Test
    void timeAndRoundFallbackWorkIndependently() {
        PlanningGuardrails time = new PlanningGuardrails(properties(50_000, 14_000, 2));
        PlanningLedgerSnapshot snapshot = new PlanningLedgerSnapshot(List.of(
                new PlanningRoundLedgerEntry(1, 100, 4000, "C1|a"),
                new PlanningRoundLedgerEntry(2, 100, 5000, "C1|b")));
        assertThat(time.beforeRound(snapshot, 8).stopReport().guardCode()).isEqualTo("G3_TOTAL_TIME");
        PlanningGuardrails rounds = new PlanningGuardrails(properties(50_000, 60_000, 2));
        assertThat(rounds.beforeRound(snapshot, 2).stopReport().guardCode()).isEqualTo("G4_MAX_ROUNDS");
    }

    private PlanningProperties properties(long tokens, long millis, int sameLimit) {
        PlanningProperties value = new PlanningProperties();
        value.setMaxTokens(tokens); value.setMaxDuration(Duration.ofMillis(millis));
        value.setMultiplier(new BigDecimal("1.2")); value.setSameFingerprintLimit(sameLimit);
        return value;
    }
}
