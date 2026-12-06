package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RevisionPolicyTests {
    private final RevisionPolicy policy = new RevisionPolicy();
    private final PlanRequest current = new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
            new BigDecimal("5000"), "文化", new BigDecimal("600"), 3, List.of("灵隐寺", "西湖"));

    @Test
    void acceptsOnlyAllowedChangesAndMustVisitAdditions() {
        RevisionDecision decision = policy.review(current, new RevisionRequest(null, null, null, null,
                new BigDecimal("6000"), new BigDecimal("700"), "亲子", 4,
                List.of("灵隐寺", "西湖", "中国丝绸博物馆")));
        assertThat(decision.accepted()).isTrue();
        assertThat(decision.diff().changes()).containsKeys("budget", "maxHotelPrice", "preferences", "maxRounds", "mustVisit");
    }

    @Test
    void rejectsDestinationDateDaysAndMustVisitRemovalWithNewSessionAdvice() {
        assertRejected(new RevisionRequest(null, "上海", null, null, null, null, null, null, null));
        assertRejected(new RevisionRequest(null, null, LocalDate.parse("2026-10-02"), null, null, null, null, null, null));
        assertRejected(new RevisionRequest(null, null, null, 4, null, null, null, null, null));
        RevisionDecision removal = policy.review(current, new RevisionRequest(null, null, null, null,
                null, null, null, null, List.of("西湖")));
        assertThat(removal.accepted()).isFalse();
        assertThat(removal.reason()).contains("不能删除");
        assertThat(removal.suggestion()).contains("新会话");
    }

    @Test
    void immutableFieldRejectionsHaveDistinctReasons() {
        List<RevisionDecision> rejected = List.of(
                policy.review(current, new RevisionRequest(null, "上海", null, null, null, null, null, null, null)),
                policy.review(current, new RevisionRequest(null, null, LocalDate.parse("2026-10-02"), null, null, null, null, null, null)),
                policy.review(current, new RevisionRequest(null, null, null, 4, null, null, null, null, null)),
                policy.review(current, new RevisionRequest(null, null, null, null, null, null, null, null, List.of("西湖"))));

        assertThat(rejected).allMatch(decision -> !decision.accepted());
        assertThat(rejected.stream().map(RevisionDecision::reason).collect(java.util.stream.Collectors.toSet()))
                .hasSize(4);
    }

    private void assertRejected(RevisionRequest revision) {
        RevisionDecision decision = policy.review(current, revision);
        assertThat(decision.accepted()).isFalse();
        assertThat(decision.suggestion()).contains("新会话");
    }
}
