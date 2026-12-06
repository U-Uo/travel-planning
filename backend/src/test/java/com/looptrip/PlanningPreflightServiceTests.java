package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class PlanningPreflightServiceTests {
    private final PlanningPreflightService preflight = new PlanningPreflightService(ConstraintCheckFixtures.data());

    @Test
    void unsupportedDestinationStopsBeforeLoop() {
        PlanningPreflightResult result = preflight.check(request("火星", "5000", List.of()));
        assertThat(result.allowed()).isFalse();
        assertThat(result.terminalState()).isEqualTo(TerminalState.UNSUPPORTED);
        assertThat(result.stopReport().guardCode()).isEqualTo("P0_UNSUPPORTED");
    }

    @Test
    void missingMustVisitAndTooLowBudgetAreInfeasible() {
        PlanningPreflightResult missing = preflight.check(request("杭州", "5000", List.of("不存在景点")));
        assertThat(missing.terminalState()).isEqualTo(TerminalState.INFEASIBLE);
        assertThat(missing.stopReport().evidence()).contains("不存在景点");

        PlanningPreflightResult budget = preflight.check(request("杭州", "2294", List.of("灵隐寺")));
        assertThat(budget.terminalState()).isEqualTo(TerminalState.INFEASIBLE);
        assertThat(budget.stopReport().evidence()).contains("合计=2295", "预算=2294");
    }

    @Test
    void exactMinimumBudgetIsFeasible() {
        for (String alias : List.of("灵隐", "灵隐寺", "灵隐飞来峰景区")) {
            PlanningPreflightResult result = preflight.check(request("杭州", "2295", List.of(alias)));
            assertThat(result.allowed()).as(alias).isTrue();
            assertThat(result.stopReport()).as(alias).isNull();
        }
    }

    private PlanRequest request(String destination, String budget, List<String> mustVisit) {
        return new PlanRequest("北京", destination, LocalDate.parse("2026-10-01"), 3,
                new BigDecimal(budget), "文化", new BigDecimal("600"), 3, mustVisit);
    }
}
