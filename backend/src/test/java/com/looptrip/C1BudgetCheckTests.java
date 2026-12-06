package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class C1BudgetCheckTests {
    private final C1BudgetCheck check = new C1BudgetCheck(ConstraintCheckFixtures.data());

    @Test
    void calculatesSnapshotPricesActualNightsAndDeduplicatedTickets() {
        PlanRequest request = ConstraintCheckFixtures.request(LocalDate.parse("2026-10-01"), 3, "2610", "520");
        ConstraintCheckResult result = check.check(request, Chapter4ScriptedPlanningPolicy.COMPLETE);
        assertThat(result.passed()).isTrue();
        assertThat(result.evidence()).anyMatch(item -> item.contains("住宿 1040"));
        assertThat(result.evidence()).anyMatch(item -> item.contains("= 2610 元"));
        assertContract(result, "C1", "预算与价格回查");
    }

    @Test
    void failsOneCentOverBudgetAndOneCentOverHotelLimit() {
        PlanRequest request = ConstraintCheckFixtures.request(LocalDate.parse("2026-10-01"), 3, "2609.99", "519.99");
        ConstraintCheckResult result = check.check(request, Chapter4ScriptedPlanningPolicy.COMPLETE);
        assertThat(result.passed()).isFalse();
        assertThat(result.evidence()).anyMatch(item -> item.contains("超过限价 519.99"));
        assertThat(result.evidence()).anyMatch(item -> item.contains("超过总预算 2609.99"));
        assertThat(result.suggestions()).isNotEmpty();
    }

    @Test
    void unknownOriginalNameFailsInsteadOfUsingModelPrice() {
        TripPlan source = Chapter4ScriptedPlanningPolicy.COMPLETE;
        TripFlight unknown = new TripFlight("FAKE001", "北京", "杭州", source.flights().outbound().departureTime(),
                source.flights().outbound().arrivalTime(), BigDecimal.ONE);
        TripPlan plan = new TripPlan(source.origin(), source.destination(), source.startDate(), source.days(),
                new RoundTripFlights(unknown, source.flights().returnFlight()), source.dailyPlans());
        ConstraintCheckResult result = check.check(ConstraintCheckFixtures.request(source.startDate(), 3, "9999", "0"), plan);
        assertThat(result.passed()).isFalse();
        assertThat(result.evidence()).anyMatch(item -> item.contains("FAKE001") && item.contains("无法在快照中回查"));
    }

    @Test
    void unknownHotelAndAttractionNamesAlsoFail() {
        TripPlan source = Chapter4ScriptedPlanningPolicy.COMPLETE;
        DailyPlan first = new DailyPlan(source.dailyPlans().get(0).date(),
                new HotelStay("模型虚构酒店", "湖滨", BigDecimal.ONE),
                java.util.List.of(new PlanActivity("模型虚构景点", "景点", java.time.LocalTime.of(9, 0),
                        java.time.LocalTime.of(10, 0), "湖滨", BigDecimal.ONE)));
        java.util.List<DailyPlan> days = new java.util.ArrayList<>(source.dailyPlans());
        days.set(0, first);
        TripPlan plan = new TripPlan(source.origin(), source.destination(), source.startDate(), source.days(), source.flights(), days);
        ConstraintCheckResult result = check.check(ConstraintCheckFixtures.request(source.startDate(), 3, "9999", "0"), plan);
        assertThat(result.passed()).isFalse();
        assertThat(result.evidence()).anyMatch(item -> item.contains("模型虚构酒店") && item.contains("无法在快照中回查"));
        assertThat(result.evidence()).anyMatch(item -> item.contains("模型虚构景点") && item.contains("无法在快照中回查"));
    }

    @Test
    void aliasesResolveToOneAttractionAndTicketIsDeduplicatedByStableId() {
        TripPlan source = Chapter4ScriptedPlanningPolicy.COMPLETE;
        DailyPlan first = new DailyPlan(source.dailyPlans().get(0).date(), source.dailyPlans().get(0).hotel(),
                java.util.List.of(
                        new PlanActivity("灵隐", "ATTRACTION", java.time.LocalTime.of(9, 0),
                                java.time.LocalTime.of(10, 0), "西湖区", BigDecimal.ZERO),
                        new PlanActivity("灵隐寺", "ATTRACTION", java.time.LocalTime.of(10, 0),
                                java.time.LocalTime.of(11, 0), "西湖区", BigDecimal.ZERO),
                        new PlanActivity("灵隐飞来峰景区", "ATTRACTION", java.time.LocalTime.of(11, 0),
                                java.time.LocalTime.of(12, 0), "西湖区", BigDecimal.ZERO)));
        java.util.List<DailyPlan> days = new java.util.ArrayList<>(source.dailyPlans());
        days.set(0, first);
        TripPlan plan = new TripPlan(source.origin(), source.destination(), source.startDate(),
                source.days(), source.flights(), days);

        ConstraintCheckResult result = check.check(
                ConstraintCheckFixtures.request(source.startDate(), 3, "9999", "0"), plan);
        assertThat(result.evidence()).filteredOn(item -> item.contains("灵隐飞来峰景区"))
                .hasSize(1);
        assertThat(result.evidence()).anyMatch(item -> item.contains("去重门票 45"));
    }

    private void assertContract(ConstraintCheckResult result, String code, String name) {
        assertThat(result.code()).isEqualTo(code);
        assertThat(result.name()).isEqualTo(name);
        assertThat(result.severity()).isEqualTo(ConstraintSeverity.HARD);
    }
}
