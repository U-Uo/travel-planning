package com.looptrip;

import java.math.BigDecimal;
import java.time.LocalTime;

public record PlanActivity(String name, String type, LocalTime startTime, LocalTime endTime,
                           String area, BigDecimal price) {
}
