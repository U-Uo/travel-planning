package com.looptrip;

import java.math.BigDecimal;
import java.util.List;

public record PlanningIntentSlots(BigDecimal budget, BigDecimal maxHotelPrice,
                                  List<String> mustVisit, String pacePreference,
                                  String destination, String question, Integer version) {
    public PlanningIntentSlots {
        mustVisit = mustVisit == null ? List.of() : List.copyOf(mustVisit);
    }
    public static PlanningIntentSlots empty() {
        return new PlanningIntentSlots(null, null, List.of(), null, null, null, null);
    }
}
