package com.looptrip;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

final class Chapter4ScriptedPlanningPolicy implements PlanGenerator {
    enum Scenario { SUCCESS, FEEDBACK, NO_FEEDBACK, MAX_ROUNDS }
    static final TripPlan INCOMPLETE = plan(2);
    static final TripPlan COMPLETE = plan(3);
    private final Scenario scenario;
    private final List<PlanGenerationInput> calls = new ArrayList<>();
    private final List<Boolean> feedbackAccepted = new ArrayList<>();

    Chapter4ScriptedPlanningPolicy(Scenario scenario) { this.scenario = scenario; }

    @Override
    public GeneratedPlan generate(PlanGenerationInput input, EventSink eventSink) {
        calls.add(input);
        boolean acceptsFeedback = input.round() > 1 && scenario == Scenario.FEEDBACK
                && input.previousProblems().stream().anyMatch(problem -> problem.contains("第 3 天"));
        feedbackAccepted.add(acceptsFeedback);
        TripPlan plan = switch (scenario) {
            case SUCCESS -> COMPLETE;
            case FEEDBACK -> acceptsFeedback ? COMPLETE : INCOMPLETE;
            case NO_FEEDBACK, MAX_ROUNDS -> INCOMPLETE;
        };
        return new GeneratedPlan(plan, "scripted-test", 10, List.of());
    }

    List<PlanGenerationInput> calls() { return List.copyOf(calls); }
    boolean feedbackAcceptedInRound(int round) { return feedbackAccepted.get(round - 1); }

    static TripPlan plan(int dayCount) {
        List<DailyPlan> dailyPlans = new ArrayList<>();
        for (int day = 0; day < dayCount; day++) {
            dailyPlans.add(new DailyPlan(LocalDate.parse("2026-10-01").plusDays(day),
                    new HotelStay("西湖湖滨课程酒店", "湖滨", new BigDecimal("520")),
                    List.of(new PlanActivity(day == 0 ? "西湖风景名胜区" : "中国丝绸博物馆", "景点",
                            LocalTime.of(9, 0), LocalTime.of(12, 0), "西湖区", BigDecimal.ZERO))));
        }
        TripFlight outbound = new TripFlight("CA1702", "北京", "杭州",
                OffsetDateTime.parse("2026-10-01T08:10:00+08:00"), OffsetDateTime.parse("2026-10-01T10:25:00+08:00"), new BigDecimal("760"));
        TripFlight inbound = new TripFlight("CA1703", "杭州", "北京",
                OffsetDateTime.parse("2026-10-03T18:10:00+08:00"), OffsetDateTime.parse("2026-10-03T20:30:00+08:00"), new BigDecimal("810"));
        return new TripPlan("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new RoundTripFlights(outbound, inbound), dailyPlans);
    }
}
