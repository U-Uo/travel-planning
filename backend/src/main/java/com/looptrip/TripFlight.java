package com.looptrip;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record TripFlight(String flightNumber, String origin, String destination,
                         OffsetDateTime departureTime, OffsetDateTime arrivalTime,
                         BigDecimal price) {
}
