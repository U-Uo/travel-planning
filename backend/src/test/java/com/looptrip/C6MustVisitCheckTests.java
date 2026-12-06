package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class C6MustVisitCheckTests {
    private final C6MustVisitCheck check = new C6MustVisitCheck(ConstraintCheckFixtures.data());

    @Test
    void commonShortNameMatchesAttractionName() {
        List<String> aliases = List.of("灵隐", "灵隐寺", "灵隐飞来峰景区");
        for (String required : aliases) {
            for (String activityName : aliases) {
                assertThat(check.check(request(List.of(required)), plan(activityName, "ATTRACTION")).passed())
                        .as("%s should match %s", required, activityName)
                        .isTrue();
            }
        }
    }

    @Test
    void matchingNameInNonAttractionActivityDoesNotSatisfyMustVisit() {
        ConstraintCheckResult result = check.check(request(List.of("灵隐")), plan("灵隐寺", "MEAL"));
        assertThat(result.passed()).isFalse();
        assertThat(result.severity()).isEqualTo(ConstraintSeverity.HARD);
        assertThat(result.evidence()).anyMatch(item -> item.contains("灵隐"));
        assertThat(result.suggestions()).isNotEmpty();
    }

    @Test
    void partialNameOutsideKnownAliasesDoesNotMatch() {
        ConstraintCheckResult result = check.check(request(List.of("西湖")), plan("西湖文化广场", "ATTRACTION"));
        assertThat(result.passed()).isFalse();
    }

    @Test
    void sessionStyleCulturalAttractionTypeStillUsesAliasResolution() {
        ConstraintCheckResult result = check.check(request(List.of("灵隐寺")),
                plan("灵隐飞来峰景区", "文化景点"));
        assertThat(result.passed()).isTrue();
        assertThat(result.evidence()).anyMatch(item ->
                item.contains("灵隐寺") && item.contains("灵隐飞来峰景区"));
    }

    private PlanRequest request(List<String> mustVisit) {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 1, new BigDecimal("5000"), "",
                new BigDecimal("600"), 2, mustVisit);
    }
    private TripPlan plan(String name, String type) {
        return ConstraintCheckFixtures.oneDay(LocalDate.parse("2026-10-01"), List.of(
                new PlanActivity(name, type, LocalTime.parse("09:00"), LocalTime.parse("10:00"), "西湖区", BigDecimal.ZERO)));
    }
}
