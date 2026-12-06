package com.looptrip;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
final class TravelToolPlanningFactQueries implements PlanningFactQueries {
    private final TravelTools tools;

    TravelToolPlanningFactQueries(TravelTools tools) {
        this.tools = tools;
    }

    @Override
    public List<FlightFact> flights(PlanRequest request) {
        List<FlightFact> outbound = tools.searchFlights(request.origin(), request.destination());
        List<FlightFact> inbound = tools.searchFlights(request.destination(), request.origin());
        if (outbound.isEmpty() || inbound.isEmpty()) return List.of();
        List<FlightFact> result = new ArrayList<>(outbound);
        result.addAll(inbound);
        return List.copyOf(result);
    }

    @Override
    public List<HotelFact> hotels(PlanRequest request) {
        return tools.searchHotels(request.destination(), request.maxNightlyPrice());
    }

    @Override
    public List<AttractionFact> attractions(PlanRequest request) {
        return tools.searchAttractions(request.destination());
    }

    @Override
    public List<WeatherFact> weather(PlanRequest request) {
        List<WeatherFact> facts = new ArrayList<>();
        for (int day = 0; day < request.days(); day++) {
            facts.addAll(tools.queryWeather(request.destination(), request.startDate().plusDays(day).toString()));
        }
        return List.copyOf(facts);
    }
}
