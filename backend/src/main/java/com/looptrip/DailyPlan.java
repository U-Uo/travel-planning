package com.looptrip;

import java.time.LocalDate;
import java.util.List;

public record DailyPlan(LocalDate date, HotelStay hotel, List<PlanActivity> activities) {
    public DailyPlan {
        activities = activities == null ? List.of() : List.copyOf(activities);
    }
}
