package com.looptrip;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

@Component
public class C1BudgetCheck implements TripPlanCheck {
    private final TravelDataService data;

    public C1BudgetCheck(TravelDataService data) { this.data = data; }
    @Override public String code() { return "C1"; }

    @Override
    public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
        List<String> evidence = new ArrayList<>();
        List<String> suggestions = new ArrayList<>();
        BigDecimal flightCost = BigDecimal.ZERO;
        BigDecimal hotelCost = BigDecimal.ZERO;
        BigDecimal ticketCost = BigDecimal.ZERO;
        boolean passed = true;

        for (String direction : List.of("去程", "返程")) {
            TripFlight flight = plan.flights() == null ? null
                    : direction.equals("去程") ? plan.flights().outbound() : plan.flights().returnFlight();
            if (flight == null || flight.flightNumber() == null) {
                passed = false; evidence.add(direction + "航班号缺失"); continue;
            }
            var fact = data.findFlightByNumber(flight.flightNumber());
            if (fact.isEmpty()) {
                passed = false; evidence.add(direction + "航班号“" + flight.flightNumber() + "”无法在快照中回查");
            } else {
                flightCost = flightCost.add(fact.get().price());
                evidence.add(direction + "航班 " + fact.get().flightNumber() + "：" + fact.get().price() + " 元");
            }
        }

        int nights = Math.max(request.days() - 1, 0);
        for (int offset = 0; offset < nights; offset++) {
            LocalDate date = request.startDate().plusDays(offset);
            DailyPlan day = plan.dailyPlans().stream().filter(item -> date.equals(item.date())).findFirst().orElse(null);
            String hotelName = day == null || day.hotel() == null ? null : day.hotel().name();
            var fact = data.findHotelByName(hotelName);
            if (fact.isEmpty()) {
                passed = false; evidence.add(date + " 的酒店“" + hotelName + "”无法在快照中回查");
                continue;
            }
            hotelCost = hotelCost.add(fact.get().nightlyPrice());
            evidence.add(date + " 住宿 " + fact.get().name() + "：" + fact.get().nightlyPrice() + " 元/晚");
            if (request.maxNightlyPrice().signum() > 0 && fact.get().nightlyPrice().compareTo(request.maxNightlyPrice()) > 0) {
                passed = false;
                evidence.add(fact.get().name() + " 每晚 " + fact.get().nightlyPrice() + " 元，超过限价 " + request.maxNightlyPrice() + " 元");
            }
        }

        Set<String> countedAttractions = new HashSet<>();
        for (DailyPlan day : plan.dailyPlans()) {
            for (PlanActivity activity : day.activities()) {
                if (!ActivityTypes.isAttraction(activity.type())) continue;
                var fact = data.resolveAttraction(request.destination(), activity.name());
                if (fact.isEmpty()) {
                    passed = false; evidence.add("景点“" + activity.name() + "”无法在快照中回查");
                } else {
                    if (!countedAttractions.add(fact.get().id())) continue;
                    ticketCost = ticketCost.add(fact.get().ticketPrice());
                    evidence.add("景点门票 " + fact.get().name() + "：" + fact.get().ticketPrice() + " 元（重复游览只计一次）");
                }
            }
        }

        BigDecimal total = flightCost.add(hotelCost).add(ticketCost);
        evidence.add("快照核算：航班 " + flightCost + " + 住宿 " + hotelCost + " + 去重门票 " + ticketCost + " = " + total + " 元");
        if (total.compareTo(request.budget()) > 0) {
            passed = false; evidence.add("核算金额 " + total + " 元超过总预算 " + request.budget() + " 元");
        }
        if (!passed) suggestions.add("使用快照中可回查且满足酒店限价的名称，并调整航班、酒店或景点以满足总预算");
        return new ConstraintCheckResult(code(), "预算与价格回查", ConstraintSeverity.HARD, passed, evidence, suggestions);
    }
}
