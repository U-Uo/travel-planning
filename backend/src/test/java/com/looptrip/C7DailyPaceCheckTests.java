package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class C7DailyPaceCheckTests {
    private final C7DailyPaceCheck check = new C7DailyPaceCheck(new ConstraintProperties());

    @Test
    void firstAndLastDaySkipAttractionMinimumAndMealAtWindowBoundaryPasses() {
        TripPlan plan = plan(List.of(day(1, List.of(meal("11:00", "11:30"))), day(2, List.of(meal("13:30", "14:00")))));
        assertThat(check.check(request(2), plan).passed()).isTrue();
    }

    @Test
    void middleDayNeedsTwoAttractionsAndMealMustOverlapWindow() {
        TripPlan plan = plan(List.of(day(1, List.of(meal("12:00", "12:30"))),
                day(2, List.of(attraction("A", "09:00", "10:00"), meal("14:00", "14:30"))),
                day(3, List.of(meal("12:00", "12:30")))));
        ConstraintCheckResult result = check.check(request(3), plan);
        assertThat(result.passed()).isFalse();
        assertThat(result.severity()).isEqualTo(ConstraintSeverity.SOFT);
        assertThat(result.evidence()).anyMatch(item -> item.contains("景点 1 个") && item.contains("MEAL=false"));
    }

    @Test
    void exactlyNineHoursPassesAndOneMinuteMoreFails() {
        PlanActivity nineHours = new PlanActivity("全天餐饮体验", "MEAL", LocalTime.of(8, 0),
                LocalTime.of(17, 0), "", BigDecimal.ZERO);
        PlanActivity nineHoursOneMinute = new PlanActivity("全天餐饮体验", "MEAL", LocalTime.of(8, 0),
                LocalTime.of(17, 1), "", BigDecimal.ZERO);
        assertThat(check.check(request(1), plan(List.of(day(1, List.of(nineHours))))).passed()).isTrue();
        ConstraintCheckResult result = check.check(request(1), plan(List.of(day(1, List.of(nineHoursOneMinute)))));
        assertThat(result.passed()).isFalse();
    }

    private PlanRequest request(int days) { return ConstraintCheckFixtures.request(LocalDate.parse("2026-10-01"), days, "5000", "600"); }
    private TripPlan plan(List<DailyPlan> days) { TripPlan base = Chapter4ScriptedPlanningPolicy.COMPLETE; return new TripPlan("北京", "杭州", LocalDate.parse("2026-10-01"), days.size(), base.flights(), days); }
    private DailyPlan day(int offset, List<PlanActivity> activities) { return new DailyPlan(LocalDate.parse("2026-10-01").plusDays(offset - 1), null, activities); }
    private PlanActivity meal(String start, String end) { return new PlanActivity("午餐", "MEAL", LocalTime.parse(start), LocalTime.parse(end), "", BigDecimal.ZERO); }
    private PlanActivity attraction(String name, String start, String end) { return new PlanActivity(name, "ATTRACTION", LocalTime.parse(start), LocalTime.parse(end), "西湖区", BigDecimal.ZERO); }
}
