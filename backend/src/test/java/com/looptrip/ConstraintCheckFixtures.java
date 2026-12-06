package com.looptrip;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

final class ConstraintCheckFixtures {
    private ConstraintCheckFixtures() {}

    static TravelDataService data() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.findAndRegisterModules();
        return new TravelDataService(mapper);
    }

    static PlanRequest request(LocalDate date, int days, String budget, String hotelLimit) {
        return new PlanRequest("北京", "杭州", date, days, new BigDecimal(budget), "文化景点",
                new BigDecimal(hotelLimit), 2);
    }

    static TripPlan oneDay(LocalDate date, List<PlanActivity> activities) {
        TripPlan base = Chapter4ScriptedPlanningPolicy.COMPLETE;
        return new TripPlan("北京", "杭州", date, 1, base.flights(),
                List.of(new DailyPlan(date, new HotelStay("西湖湖滨课程酒店", "湖滨", new BigDecimal("1")), activities)));
    }
}
