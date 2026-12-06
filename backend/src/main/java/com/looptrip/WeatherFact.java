package com.looptrip;

import java.time.LocalDate;

public record WeatherFact(String city, LocalDate date, String condition, Integer minTemperature,
                          Integer maxTemperature, Integer precipitationProbability) {
}
