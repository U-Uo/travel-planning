package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class Chapter6PlanningEngineTests {
    @Test
    void preflightStopNeverCallsGenerator() {
        PlanGenerator generator = (input, sink) -> { throw new AssertionError("预检失败时不能调用模型"); };
        PlanningPreflight preflight = request -> PlanningPreflightResult.stopped(TerminalState.UNSUPPORTED,
                new StopReport("P0_UNSUPPORTED", "无覆盖", "杭州外", "换城市"));
        PlanningResult result = engine(generator, preflight, new TripPlanConstraintReview(List.of()), new AdvancingClock()).plan(request(3));
        assertThat(result.terminalState()).isEqualTo(TerminalState.UNSUPPORTED);
        assertThat(result.roundsUsed()).isZero();
    }

    @Test
    void retryableFailureRetriesInsideSameRoundAndSuccessCountsOnce() {
        AtomicInteger calls = new AtomicInteger();
        PlanGenerator generator = (input, sink) -> {
            if (calls.incrementAndGet() < 3) throw new ModelCallException("HTTP 503", new RuntimeException(), true);
            return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "model", 10, List.of());
        };
        CountingSleeper sleeper = new CountingSleeper();
        TravelPlanningEngine engine = engine(generator, request -> PlanningPreflightResult.proceed(),
                new TripPlanConstraintReview(List.of()), new AdvancingClock(), sleeper);
        PlanningResult result = engine.plan(request(3));
        assertThat(result.terminalState()).isEqualTo(TerminalState.SUCCESS);
        assertThat(result.roundsUsed()).isEqualTo(1);
        assertThat(calls).hasValue(3);
        assertThat(sleeper.calls).isEqualTo(2);
    }

    @Test
    void exhaustedTechnicalRetriesPropagateFor502AndDoNotBecomeGuarded() {
        AtomicInteger calls = new AtomicInteger();
        ModelCallException failure = new ModelCallException("HTTP 503", new RuntimeException(), true);
        PlanGenerator generator = (input, sink) -> { calls.incrementAndGet(); throw failure; };
        assertThatThrownBy(() -> engine(generator, request -> PlanningPreflightResult.proceed(),
                new TripPlanConstraintReview(List.of()), new AdvancingClock()).plan(request(3))).isSameAs(failure);
        assertThat(calls).hasValue(3);
    }

    @Test
    void unchangedHardFingerprintStopsBeforeThirdGeneration() {
        AtomicInteger calls = new AtomicInteger();
        PlanGenerator generator = (input, sink) -> {
            calls.incrementAndGet();
            return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "model", 10, List.of());
        };
        TripPlanCheck failure = new TripPlanCheck() {
            public String code() { return "C6"; }
            public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
                return new ConstraintCheckResult("C6", "必去景点", ConstraintSeverity.HARD, false,
                        List.of("缺少灵隐寺"), List.of("加入灵隐寺"));
            }
        };
        PlanningResult result = engine(generator, request -> PlanningPreflightResult.proceed(),
                new TripPlanConstraintReview(List.of(failure)), new AdvancingClock()).plan(request(5));
        assertThat(calls).hasValue(2);
        assertThat(result.terminalState()).isEqualTo(TerminalState.GUARDED);
        assertThat(result.stopReport().guardCode()).isEqualTo("G1_NO_PROGRESS");
    }

    private TravelPlanningEngine engine(PlanGenerator generator, PlanningPreflight preflight,
                                        TripPlanConstraintReview review, Clock clock) {
        return engine(generator, preflight, review, clock, new CountingSleeper());
    }

    private TravelPlanningEngine engine(PlanGenerator generator, PlanningPreflight preflight,
                                        TripPlanConstraintReview review, Clock clock, RetrySleeper sleeper) {
        PlanningProperties properties = new PlanningProperties();
        properties.setMaxTokens(100_000); properties.setMaxDuration(java.time.Duration.ofMinutes(5));
        return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(), review,
                preflight, new PlanningGuardrails(properties),
                new EstimatedTokenCounter(new ObjectMapper().findAndRegisterModules()), clock, sleeper);
    }

    private PlanRequest request(int maxRounds) {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化", new BigDecimal("600"), maxRounds);
    }

    private static class CountingSleeper extends RetrySleeper {
        int calls;
        @Override public void sleep(long millis) { assertThat(millis).isEqualTo(500); calls++; }
    }

    private static class AdvancingClock extends Clock {
        private Instant current = Instant.parse("2026-10-01T00:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { Instant value = current; current = current.plusMillis(100); return value; }
    }
}
