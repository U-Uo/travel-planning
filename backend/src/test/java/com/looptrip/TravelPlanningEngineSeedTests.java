package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class TravelPlanningEngineSeedTests {
    @Test
    void seedFeedsPreviousPlanAndProblemsIntoFirstRound() {
        AtomicReference<PlanGenerationInput> seen = new AtomicReference<>();
        PlanGenerator generator = (input, sink) -> {
            seen.set(input);
            return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "model", 1, List.of());
        };
        TravelPlanningEngine engine = new TravelPlanningEngine(generator, new BasicContractReview(),
                new TripPlanFormatter(), new TripPlanConstraintReview(List.of()));
        PlanningSeed seed = new PlanningSeed(Chapter4ScriptedPlanningPolicy.INCOMPLETE, List.of("缺少第 3 天"));

        engine.plan(request(), seed);

        assertThat(seen.get().previousPlan()).isSameAs(seed.previousPlan());
        assertThat(seen.get().previousProblems()).containsExactly("缺少第 3 天");
        assertThat(seen.get().revision()).isTrue();
    }

    private PlanRequest request() {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化", new BigDecimal("600"), 3);
    }
}
