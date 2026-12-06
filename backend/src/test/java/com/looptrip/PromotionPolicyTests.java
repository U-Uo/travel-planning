package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

class PromotionPolicyTests {
    private final PreferenceProperties properties = properties();
    private final PromotionPolicy policy = new PromotionPolicy(properties);

    @Test
    void reportsAllFourPromotionOutcomes() {
        assertThat(policy.evaluate(List.of(record("s1", "INCREASE", ""),
                record("s2", "INCREASE", ""))).state()).isEqualTo(PreferencePromotionState.WAIT);
        assertThat(policy.evaluate(List.of(record("s1", "INCREASE", ""),
                record("s2", "DECREASE", ""), record("s3", "INCREASE", ""))).state())
                .isEqualTo(PreferencePromotionState.REJECT);
        assertThat(policy.evaluate(List.of(record("s1", "INCREASE", ""),
                record("s2", "INCREASE", ""), record("s3", "INCREASE", ""))).state())
                .isEqualTo(PreferencePromotionState.CONFIRM_REQUIRED);
        assertThat(policy.evaluate(List.of(record("s1", "SET:民宿", "带孩子"),
                record("s2", "SET:民宿", "带孩子"), record("s3", "SET:民宿", "带孩子"))).state())
                .isEqualTo(PreferencePromotionState.CONDITIONAL_CONFIRM_REQUIRED);
    }

    private RevisionRecord record(String session, String direction, String condition) {
        return new RevisionRecord(session + direction, session, "budget", "100", "200",
                direction, condition, Instant.parse("2026-01-01T00:00:00Z"));
    }

    private static PreferenceProperties properties() {
        PreferenceProperties value = new PreferenceProperties();
        value.setMinSessions(3);
        return value;
    }
}
