package com.looptrip;

import java.util.List;

interface PlanningFactQueries {
    List<FlightFact> flights(PlanRequest request);
    List<HotelFact> hotels(PlanRequest request);
    List<AttractionFact> attractions(PlanRequest request);
    List<WeatherFact> weather(PlanRequest request);
    default boolean compatibilityMode() { return false; }

    static PlanningFactQueries compatibility() {
        return new PlanningFactQueries() {
            @Override public List<FlightFact> flights(PlanRequest request) { return null; }
            @Override public List<HotelFact> hotels(PlanRequest request) { return null; }
            @Override public List<AttractionFact> attractions(PlanRequest request) { return null; }
            @Override public List<WeatherFact> weather(PlanRequest request) { return null; }
            @Override public boolean compatibilityMode() { return true; }
        };
    }
}
