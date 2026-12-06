package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class C3ClosedDayCheckTests {
    private final C3ClosedDayCheck check = new C3ClosedDayCheck(ConstraintCheckFixtures.data());

    @Test
    void mondayMatchesChineseClosedDay() {
        LocalDate monday = LocalDate.parse("2026-10-05");
        ConstraintCheckResult result = check.check(request(monday), plan(monday, "中国丝绸博物馆"));
        assertThat(result.passed()).isFalse();
        assertThat(result.evidence()).contains("2026-10-05 为星期一，景点“中国丝绸博物馆”闭馆");
    }

    @Test
    void nonClosedDayPassesAndUnknownAttractionFails() {
        LocalDate tuesday = LocalDate.parse("2026-10-06");
        assertThat(check.check(request(tuesday), plan(tuesday, "中国丝绸博物馆")).passed()).isTrue();
        assertThat(check.check(request(tuesday), plan(tuesday, "模型虚构景点")).passed()).isFalse();
    }

    private TripPlan plan(LocalDate date, String name) {
        return ConstraintCheckFixtures.oneDay(date, List.of(new PlanActivity(name, "景点", LocalTime.of(10, 0),
                LocalTime.of(11, 0), "西湖区", BigDecimal.ZERO)));
    }
    private PlanRequest request(LocalDate date) { return ConstraintCheckFixtures.request(date, 1, "5000", "0"); }
}
