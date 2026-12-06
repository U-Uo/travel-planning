package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class C5RouteContinuityCheckTests {
    private final ConstraintProperties properties = new ConstraintProperties();
    private final C5RouteContinuityCheck check = new C5RouteContinuityCheck(properties);

    @Test
    void fortyMinuteBoundaryPassesAndThirtyNineMinutesFails() {
        assertThat(check.check(request(), plan(activity("A", "ATTRACTION", "甲区", "09:00", "10:00"),
                activity("B", "ATTRACTION", "乙区", "10:40", "11:40"))).passed()).isTrue();
        ConstraintCheckResult failed = check.check(request(), plan(activity("A", "ATTRACTION", "甲区", "09:00", "10:00"),
                activity("B", "ATTRACTION", "乙区", "10:39", "11:40")));
        assertThat(failed.passed()).isFalse();
        assertThat(failed.severity()).isEqualTo(ConstraintSeverity.SOFT);
        assertThat(failed.evidence()).anyMatch(item -> item.contains("39 分钟"));
    }

    @Test
    void transferMakesCrossAreaConnectionExplicitButCrossingCountStillReported() {
        ConstraintCheckResult result = check.check(request(), plan(
                activity("A", "ATTRACTION", "甲区", "09:00", "10:00"),
                activity("地铁", "TRANSFER", "线路", "10:00", "10:20"),
                activity("B", "ATTRACTION", "乙区", "10:20", "11:20")));
        assertThat(result.passed()).isTrue();
        assertThat(result.evidence()).anyMatch(item -> item.contains("跨区 1 次"));
    }

    @Test
    void moreThanTwoCrossingsFails() {
        ConstraintCheckResult result = check.check(request(), plan(
                activity("A", "ATTRACTION", "一区", "08:00", "09:00"), activity("B", "ATTRACTION", "二区", "09:40", "10:40"),
                activity("C", "ATTRACTION", "三区", "11:20", "12:20"), activity("D", "ATTRACTION", "四区", "13:00", "14:00")));
        assertThat(result.passed()).isFalse();
        assertThat(result.evidence()).anyMatch(item -> item.contains("跨区 3 次"));
    }

    private PlanRequest request() { return ConstraintCheckFixtures.request(LocalDate.parse("2026-10-01"), 1, "5000", "600"); }
    private TripPlan plan(PlanActivity... activities) { return ConstraintCheckFixtures.oneDay(LocalDate.parse("2026-10-01"), List.of(activities)); }
    private PlanActivity activity(String name, String type, String area, String start, String end) {
        return new PlanActivity(name, type, LocalTime.parse(start), LocalTime.parse(end), area, BigDecimal.ZERO);
    }
}
