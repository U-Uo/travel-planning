package com.looptrip;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
public class TravelDataService {

    private static final Map<String, String> CITY_ALIASES = Map.ofEntries(
            Map.entry("杭州", "杭州"), Map.entry("杭州市", "杭州"),
            Map.entry("浙江杭州", "杭州"), Map.entry("浙江省杭州", "杭州"),
            Map.entry("浙江省杭州市", "杭州"), Map.entry("北京", "北京"),
            Map.entry("北京市", "北京")
    );

    private final List<FlightFact> flights;
    private final List<HotelFact> hotels;
    private final List<AttractionFact> attractions;
    private final List<WeatherFact> weather;
    private final AttractionNameResolver attractionNames;

    public TravelDataService(ObjectMapper objectMapper) {
        this.flights = load(objectMapper, "facts/flights.json", new TypeReference<>() {}, this::validateFlight);
        this.hotels = load(objectMapper, "facts/hotels.json", new TypeReference<>() {}, this::validateHotel);
        this.attractions = load(objectMapper, "facts/attractions.json", new TypeReference<>() {}, this::validateAttraction);
        this.weather = load(objectMapper, "facts/weather.json", new TypeReference<>() {}, this::validateWeather);
        this.attractionNames = new AttractionNameResolver(attractions);
    }

    public List<FlightFact> searchFlights(String origin, String destination) {
        String normalizedOrigin = normalizeCity(origin);
        String normalizedDestination = normalizeCity(destination);
        if (normalizedOrigin == null || normalizedDestination == null) return List.of();
        return flights.stream()
                .filter(item -> item.origin().equals(normalizedOrigin) && item.destination().equals(normalizedDestination))
                .toList();
    }

    public List<HotelFact> searchHotels(String destination, BigDecimal maxNightlyPrice) {
        String city = normalizeCity(destination);
        if (city == null) return List.of();
        BigDecimal limit = maxNightlyPrice == null ? BigDecimal.ZERO : maxNightlyPrice;
        return hotels.stream()
                .filter(item -> item.city().equals(city))
                .filter(item -> limit.signum() == 0 || item.nightlyPrice().compareTo(limit) <= 0)
                .toList();
    }

    public List<AttractionFact> searchAttractions(String destination) {
        String city = normalizeCity(destination);
        if (city == null) return List.of();
        return attractions.stream().filter(item -> item.city().equals(city)).toList();
    }

    public List<WeatherFact> queryWeather(String destination, LocalDate date) {
        String city = normalizeCity(destination);
        if (city == null || date == null) return List.of();
        return weather.stream().filter(item -> item.city().equals(city) && item.date().equals(date)).toList();
    }

    public Optional<FlightFact> findFlightByNumber(String flightNumber) {
        if (flightNumber == null || flightNumber.isBlank()) return Optional.empty();
        String name = flightNumber.strip();
        return flights.stream().filter(item -> item.flightNumber().equals(name)).findFirst();
    }

    public Optional<HotelFact> findHotelByName(String hotelName) {
        if (hotelName == null || hotelName.isBlank()) return Optional.empty();
        String name = hotelName.strip();
        return hotels.stream().filter(item -> item.name().equals(name)).findFirst();
    }

    public Optional<AttractionFact> findAttractionByName(String attractionName) {
        if (attractionName == null || attractionName.isBlank()) return Optional.empty();
        List<AttractionFact> matches = attractions.stream()
                .filter(item -> attractionNames.resolve(item.city(), attractionName)
                        .map(found -> found.id().equals(item.id())).orElse(false))
                .toList();
        return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
    }

    public Optional<AttractionFact> resolveAttraction(String destination, String attractionName) {
        String city = normalizeCity(destination);
        if (city == null || attractionName == null || attractionName.isBlank()) return Optional.empty();
        return attractionNames.resolve(city, attractionName);
    }

    public boolean supportsDestination(String destination) {
        String city = normalizeCity(destination);
        if (city == null) return false;
        return hotels.stream().anyMatch(item -> item.city().equals(city))
                && attractions.stream().anyMatch(item -> item.city().equals(city))
                && weather.stream().anyMatch(item -> item.city().equals(city));
    }

    private String normalizeCity(String input) {
        if (input == null) return null;
        return CITY_ALIASES.get(input.strip().replaceAll("\\s+", ""));
    }

    private <T> List<T> load(ObjectMapper objectMapper, String path, TypeReference<List<T>> type,
                             Consumer<T> validator) {
        try (var input = new ClassPathResource(path).getInputStream()) {
            List<T> values = objectMapper.readValue(input, type);
            if (values == null || values.isEmpty()) {
                throw new TravelDataConfigurationException(path + " 必须包含至少一条记录");
            }
            for (int index = 0; index < values.size(); index++) {
                try {
                    validator.accept(values.get(index));
                } catch (RuntimeException exception) {
                    throw new TravelDataConfigurationException(path + " 第 " + (index + 1) + " 条记录无效: " + exception.getMessage(), exception);
                }
            }
            return List.copyOf(values);
        } catch (TravelDataConfigurationException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new TravelDataConfigurationException("无法加载旅行事实快照 " + path + ": " + exception.getMessage(), exception);
        }
    }

    private void validateFlight(FlightFact fact) {
        requireText(fact.flightNumber(), "flightNumber"); requireText(fact.origin(), "origin");
        requireText(fact.destination(), "destination"); requirePresent(fact.departureTime(), "departureTime");
        requirePresent(fact.arrivalTime(), "arrivalTime"); requireNonNegative(fact.price(), "price");
        if (!fact.arrivalTime().isAfter(fact.departureTime())) throw new IllegalArgumentException("arrivalTime 必须晚于 departureTime");
    }

    private void validateHotel(HotelFact fact) {
        requireText(fact.name(), "name"); requireText(fact.city(), "city"); requireText(fact.area(), "area");
        requireNonNegative(fact.nightlyPrice(), "nightlyPrice"); requirePresent(fact.rating(), "rating");
    }

    private void validateAttraction(AttractionFact fact) {
        requireText(fact.id(), "id"); requireText(fact.name(), "name"); requirePresent(fact.aliases(), "aliases");
        requireText(fact.city(), "city"); requireText(fact.area(), "area");
        requireNonNegative(fact.ticketPrice(), "ticketPrice"); requireText(fact.openingTime(), "openingTime");
        requirePresent(fact.closingDays(), "closingDays"); requireNonNegative(fact.recommendedDurationHours(), "recommendedDurationHours");
    }

    private void validateWeather(WeatherFact fact) {
        requireText(fact.city(), "city"); requirePresent(fact.date(), "date"); requireText(fact.condition(), "condition");
        requirePresent(fact.minTemperature(), "minTemperature"); requirePresent(fact.maxTemperature(), "maxTemperature");
        requirePresent(fact.precipitationProbability(), "precipitationProbability");
        if (fact.minTemperature() > fact.maxTemperature()) throw new IllegalArgumentException("minTemperature 不能高于 maxTemperature");
        if (fact.precipitationProbability() < 0 || fact.precipitationProbability() > 100) throw new IllegalArgumentException("precipitationProbability 必须在 0 到 100 之间");
    }

    private void requireText(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " 不能为空");
    }

    private void requirePresent(Object value, String field) {
        if (value == null) throw new IllegalArgumentException(field + " 不能为空");
    }

    private void requireNonNegative(BigDecimal value, String field) {
        requirePresent(value, field);
        if (value.signum() < 0) throw new IllegalArgumentException(field + " 不能为负数");
    }
}
