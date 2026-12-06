package com.looptrip;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RevisionRequest(String origin, String destination, LocalDate startDate, Integer days,
                              BigDecimal budget, BigDecimal maxHotelPrice, String preferences,
                              Integer maxRounds, List<String> mustVisit) {
}
