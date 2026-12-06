package com.looptrip;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record PlanRequest(String origin, String destination, LocalDate startDate, int days,
                          BigDecimal budget, String preferences, BigDecimal maxNightlyPrice,
                          int maxRounds, List<String> mustVisit) {
    public PlanRequest {
        mustVisit = mustVisit == null ? List.of() : mustVisit.stream()
                .filter(value -> value != null && !value.isBlank()).map(String::strip).distinct().toList();
    }

    public PlanRequest(String origin, String destination, LocalDate startDate, int days,
                       BigDecimal budget, String preferences, BigDecimal maxNightlyPrice,
                       int maxRounds) {
        this(origin, destination, startDate, days, budget, preferences, maxNightlyPrice, maxRounds, List.of());
    }
}
