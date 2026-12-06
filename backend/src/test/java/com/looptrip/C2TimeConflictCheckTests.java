package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class C2TimeConflictCheckTests {
    private final C2TimeConflictCheck check = new C2TimeConflictCheck();

    @Test
    void adjacentActivitiesMayShareBoundary() {
        TripPlan plan = plan(activity("A", "09:00", "10:00"), activity("B", "10:00", "11:00"));
        ConstraintCheckResult result = check.check(request(), plan);
        assertThat(result.passed()).isTrue();
        assertThat(result.severity()).isEqualTo(ConstraintSeverity.HARD);
    }

    @Test
    void overlapAndNonPositiveDurationFail() {
        TripPlan plan = plan(activity("A", "09:00", "10:30"), activity("B", "10:00", "11:00"), activity("C", "12:00", "12:00"));
        ConstraintCheckResult result = check.check(request(), plan);
        assertThat(result.passed()).isFalse();
        assertThat(result.evidence()).anyMatch(item -> item.contains("时间重叠"));
        assertThat(result.evidence()).anyMatch(item -> item.contains("结束时间必须晚于开始时间"));
    }

    private PlanActivity activity(String name, String start, String end) {
        return new PlanActivity(name, "其他", LocalTime.parse(start), LocalTime.parse(end), "湖滨", BigDecimal.ZERO);
    }
    private TripPlan plan(PlanActivity... activities) { return ConstraintCheckFixtures.oneDay(LocalDate.parse("2026-10-01"), List.of(activities)); }
    private PlanRequest request() { return ConstraintCheckFixtures.request(LocalDate.parse("2026-10-01"), 1, "5000", "0"); }
}
