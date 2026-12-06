package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.json.JacksonTester;

class TravelDataServiceTests {

    private TravelDataService service;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();
        service = new TravelDataService(objectMapper);
    }

    @Test
    void queriesAllFourSnapshots() {
        assertThat(service.searchFlights("北京", "杭州")).hasSize(2).allMatch(item -> item.price().signum() >= 0);
        assertThat(service.searchHotels("杭州", new BigDecimal("600"))).hasSize(2).allMatch(item -> item.nightlyPrice().compareTo(new BigDecimal("600")) <= 0);
        assertThat(service.searchAttractions("杭州")).hasSize(3).allMatch(item -> item.openingTime() != null);
        assertThat(service.queryWeather("杭州", LocalDate.parse("2026-10-01"))).singleElement().satisfies(item -> assertThat(item.condition()).isEqualTo("多云"));
    }

    @Test
    void supportsExplicitCommonCitySpellings() {
        assertThat(service.searchFlights(" 北京市 ", " 浙江杭州 ")).hasSize(2);
        assertThat(service.searchHotels("杭州市", BigDecimal.ZERO)).hasSize(3);
        assertThat(service.searchAttractions("浙江省杭州市")).hasSize(3);
        assertThat(service.queryWeather(" 浙江省杭州 ", LocalDate.parse("2026-10-02"))).hasSize(1);
    }

    @Test
    void unknownCitiesAndDatesReturnEmptyLists() {
        assertThat(service.searchFlights("火星", "杭州")).isEmpty();
        assertThat(service.searchHotels("火星", BigDecimal.ZERO)).isEmpty();
        assertThat(service.searchAttractions("火星")).isEmpty();
        assertThat(service.queryWeather("火星", LocalDate.parse("2026-10-01"))).isEmpty();
        assertThat(service.queryWeather("杭州", LocalDate.parse("2030-01-01"))).isEmpty();
    }

    @Test
    void resolvesAllAttractionAliasesToTheSameStableId() {
        for (String alias : java.util.List.of("灵隐", "灵隐寺", "灵隐飞来峰景区")) {
            assertThat(service.resolveAttraction("杭州", alias))
                    .get().extracting(AttractionFact::id)
                    .isEqualTo("hangzhou-lingyin-feilaifeng");
        }
        assertThat(service.resolveAttraction("杭州", "西湖文化广场")).isEmpty();
    }
}
