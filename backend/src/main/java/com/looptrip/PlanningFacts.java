package com.looptrip;

import java.util.ArrayList;
import java.util.List;

public record PlanningFacts(
        FactSourceResult<FlightFact> flights,
        FactSourceResult<HotelFact> hotels,
        FactSourceResult<AttractionFact> attractions,
        FactSourceResult<WeatherFact> weather) {

    public static PlanningFacts absent() {
        return new PlanningFacts(null, null, null, null);
    }

    static PlanningFacts compatibility() {
        return new PlanningFacts(FactSourceResult.available(List.of(), 0),
                FactSourceResult.available(List.of(), 0),
                FactSourceResult.available(List.of(), 0),
                FactSourceResult.available(List.of(), 0));
    }

    public boolean complete() {
        return flights != null && hotels != null && attractions != null && weather != null;
    }

    public boolean present() {
        return complete();
    }

    public List<String> requiredFailures() {
        if (!complete()) return List.of("旅行事实快照尚未完成");
        List<String> failures = new ArrayList<>();
        if (!flights.available()) failures.add("flights: " + describe(flights));
        if (!hotels.available()) failures.add("hotels: " + describe(hotels));
        return List.copyOf(failures);
    }

    public List<String> warnings() {
        if (!complete()) return List.of();
        List<String> warnings = new ArrayList<>();
        if (!attractions.available()) warnings.add("attractions: " + describe(attractions));
        if (!weather.available()) warnings.add("weather: " + describe(weather));
        return List.copyOf(warnings);
    }

    @SuppressWarnings("unchecked")
    PlanningFacts with(FactSourceUpdate update) {
        return switch (update.source()) {
            case FLIGHTS -> new PlanningFacts((FactSourceResult<FlightFact>) update.result(), hotels, attractions, weather);
            case HOTELS -> new PlanningFacts(flights, (FactSourceResult<HotelFact>) update.result(), attractions, weather);
            case ATTRACTIONS -> new PlanningFacts(flights, hotels,
                    (FactSourceResult<AttractionFact>) update.result(), weather);
            case WEATHER -> new PlanningFacts(flights, hotels, attractions,
                    (FactSourceResult<WeatherFact>) update.result());
        };
    }

    private String describe(FactSourceResult<?> result) {
        return result.reason().isBlank() ? result.status().name() : result.reason();
    }
}
