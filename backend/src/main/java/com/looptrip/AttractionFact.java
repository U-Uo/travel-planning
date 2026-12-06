package com.looptrip;

import java.math.BigDecimal;
import java.util.List;

public record AttractionFact(String id, String name, List<String> aliases,
                             String city, String area, BigDecimal ticketPrice,
                             String openingTime, List<String> closingDays,
                             BigDecimal recommendedDurationHours) {
    public AttractionFact {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }
}
