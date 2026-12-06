package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

class TravelToolsTests {

    private TravelTools tools;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();
        tools = new TravelTools(new TravelDataService(objectMapper));
    }

    @Test
    void registersFourToolsWithDetailedDescriptionsAndSchemas() {
        List<ToolCallback> callbacks = Arrays.asList(ToolCallbacks.from(tools));
        assertThat(callbacks).extracting(callback -> callback.getToolDefinition().name())
                .containsExactlyInAnyOrder("searchFlights", "searchHotels", "searchAttractions", "queryWeather");

        assertTool(callbacks, "searchFlights", List.of("origin", "destination"), List.of("flightNumber", "departureTime", "price"));
        assertTool(callbacks, "searchHotels", List.of("destination", "maxNightlyPrice"), List.of("name", "nightlyPrice", "rating"));
        assertTool(callbacks, "searchAttractions", List.of("destination"), List.of("ticketPrice", "openingTime", "closingDays"));
        assertTool(callbacks, "queryWeather", List.of("destination", "date"), List.of("minTemperature", "maxTemperature", "precipitationProbability"));
    }

    @Test
    void toolsReturnFactsAndEmptyResultsWithoutFallbacks() {
        assertThat(tools.searchFlights("北京", "杭州")).hasSize(2);
        assertThat(tools.searchHotels("杭州", new BigDecimal("400"))).hasSize(1);
        assertThat(tools.searchAttractions("杭州")).hasSize(3);
        assertThat(tools.queryWeather("杭州", "2026-10-01")).hasSize(1);
        assertThat(tools.searchFlights("未知城", "杭州")).isEmpty();
        assertThat(tools.searchHotels("未知城", BigDecimal.ZERO)).isEmpty();
        assertThat(tools.searchAttractions("未知城")).isEmpty();
        assertThat(tools.queryWeather("未知城", "2026-10-01")).isEmpty();
        assertThat(tools.queryWeather("杭州", "错误日期")).isEmpty();
    }

    @Test
    void eventSinkFailureDoesNotInterruptToolExecution() {
        try (PlanningEventContext.Scope ignored = PlanningEventContext.bind(1, event -> {
            throw new IllegalStateException("event store unavailable");
        })) {
            assertThat(tools.searchFlights("北京", "杭州")).hasSize(2);
        }
    }

    private void assertTool(List<ToolCallback> callbacks, String name, List<String> parameters, List<String> returnFields) {
        var definition = callbacks.stream().filter(callback -> callback.getToolDefinition().name().equals(name)).findFirst().orElseThrow().getToolDefinition();
        assertThat(definition.description()).contains("返回", "空列表", "课程快照");
        assertThat(definition.inputSchema()).contains(parameters.toArray(String[]::new));
        String result = callbacks.stream().filter(callback -> callback.getToolDefinition().name().equals(name)).findFirst().orElseThrow().call(sampleInput(name));
        assertThat(result).contains(returnFields.toArray(String[]::new));
    }

    private String sampleInput(String name) {
        return switch (name) {
            case "searchFlights" -> "{\"origin\":\"北京\",\"destination\":\"杭州\"}";
            case "searchHotels" -> "{\"destination\":\"杭州\",\"maxNightlyPrice\":600}";
            case "searchAttractions" -> "{\"destination\":\"杭州\"}";
            case "queryWeather" -> "{\"destination\":\"杭州\",\"date\":\"2026-10-01\"}";
            default -> throw new IllegalArgumentException(name);
        };
    }
}
