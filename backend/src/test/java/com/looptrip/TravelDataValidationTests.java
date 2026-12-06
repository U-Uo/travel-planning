package com.looptrip;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class TravelDataValidationTests {

    @Test
    void malformedSnapshotReportsResourceNameAndParseCause() throws Exception {
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        when(objectMapper.readValue(any(java.io.InputStream.class), any(com.fasterxml.jackson.core.type.TypeReference.class)))
                .thenThrow(new IOException("invalid JSON"));

        assertThatThrownBy(() -> new TravelDataService(objectMapper))
                .isInstanceOf(TravelDataConfigurationException.class)
                .hasMessageContaining("facts/flights.json")
                .hasMessageContaining("invalid JSON");
    }

    @Test
    void missingCriticalFieldReportsRecordAndField() throws Exception {
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        when(objectMapper.readValue(any(java.io.InputStream.class), any(com.fasterxml.jackson.core.type.TypeReference.class)))
                .thenReturn(List.of(new FlightFact(null, "北京", "杭州",
                        java.time.OffsetDateTime.parse("2026-10-01T08:10:00+08:00"),
                        java.time.OffsetDateTime.parse("2026-10-01T10:25:00+08:00"),
                        new java.math.BigDecimal("760"))));

        assertThatThrownBy(() -> new TravelDataService(objectMapper))
                .isInstanceOf(TravelDataConfigurationException.class)
                .hasMessageContaining("facts/flights.json 第 1 条记录无效")
                .hasMessageContaining("flightNumber 不能为空");
    }

    @Test
    void duplicateAttractionIdAndAliasAreRejectedClearly() {
        AttractionFact first = attraction("first", "甲景点", List.of("共同简称"));
        AttractionFact duplicateId = attraction("first", "乙景点", List.of("乙"));
        assertThatThrownBy(() -> new AttractionNameResolver(List.of(first, duplicateId)))
                .isInstanceOf(TravelDataConfigurationException.class)
                .hasMessageContaining("id 重复", "first");

        AttractionFact conflictingAlias = attraction("second", "乙景点", List.of("共同简称"));
        assertThatThrownBy(() -> new AttractionNameResolver(List.of(first, conflictingAlias)))
                .isInstanceOf(TravelDataConfigurationException.class)
                .hasMessageContaining("别名冲突", "共同简称", "first", "second");
    }

    private AttractionFact attraction(String id, String name, List<String> aliases) {
        return new AttractionFact(id, name, aliases, "杭州", "西湖区", BigDecimal.ZERO,
                "09:00-17:00", List.of(), BigDecimal.ONE);
    }
}
