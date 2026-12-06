package com.looptrip;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class EstimatedTokenCounter {
    private final ObjectMapper objectMapper;

    public EstimatedTokenCounter(ObjectMapper objectMapper) { this.objectMapper = objectMapper; }

    public long estimateCharactersAsTokens(PlanGenerationInput input, GeneratedPlan output) {
        return serialize(input).length() + serialize(output.tripPlan()).length()
                + output.generationProblems().stream().mapToLong(String::length).sum();
    }

    private String serialize(Object value) {
        if (value == null) return "null";
        try { return objectMapper.writeValueAsString(value); }
        catch (JsonProcessingException exception) { return String.valueOf(value); }
    }
}
