package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class C4OpeningHoursCheckTests {
    private final C4OpeningHoursCheck check = new C4OpeningHoursCheck(ConstraintCheckFixtures.data());
    private final LocalDate date = LocalDate.parse("2026-10-01");

    @Test
    void exactOpeningAndClosingBoundariesPass() {
        ConstraintCheckResult result = check.check(request(), plan(activity("灵隐飞来峰景区", "景点", "07:30", "17:30")));
        assertThat(result.passed()).isTrue();
    }

    @Test
    void activityOutsideEitherBoundaryFails() {
        ConstraintCheckResult early = check.check(request(), plan(activity("灵隐飞来峰景区", "景点", "07:29", "08:30")));
        ConstraintCheckResult late = check.check(request(), plan(activity("灵隐飞来峰景区", "景点", "16:30", "17:31")));
        assertThat(early.passed()).isFalse();
        assertThat(late.passed()).isFalse();
    }

    @Test
    void mealsAndTransportAreNotChecked() {
        TripPlan plan = plan(activity("早餐", "餐饮", "01:00", "02:00"), activity("机场交通", "交通", "23:00", "23:59"));
        assertThat(check.check(request(), plan).passed()).isTrue();
    }

    private PlanActivity activity(String name, String type, String start, String end) {
        return new PlanActivity(name, type, LocalTime.parse(start), LocalTime.parse(end), "西湖区", BigDecimal.ZERO);
    }
    private TripPlan plan(PlanActivity... activities) { return ConstraintCheckFixtures.oneDay(date, List.of(activities)); }
    private PlanRequest request() { return ConstraintCheckFixtures.request(date, 1, "5000", "0"); }
}
