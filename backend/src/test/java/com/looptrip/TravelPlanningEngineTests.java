package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class TravelPlanningEngineTests {

    @Test
    void rejectsInvalidMaxRoundsBeforeGeneration() {
        PlanGenerator generator = (input, events) -> { throw new AssertionError("不应调用生成器"); };
        assertThatThrownBy(() -> engine(generator).plan(request(0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("最大轮次必须在 1 到 5 之间");
    }

    @Test
    void modelFailurePropagatesWithoutFallbackCandidate() {
        ModelCallException failure = new ModelCallException("模型调用失败，请稍后重试", new RuntimeException("upstream"));
        assertThatThrownBy(() -> engine((input, events) -> { throw failure; }).plan(request(2)))
                .isSameAs(failure);
    }

    @Test
    void parseFailureBecomesFeedbackForNextRound() {
        java.util.List<PlanGenerationInput> calls = new java.util.ArrayList<>();
        PlanGenerator generator = (input, events) -> {
            calls.add(input);
            if (input.round() == 1) return new GeneratedPlan(null, "model", 10,
                    java.util.List.of("结构化结果解析失败：invalid JSON"));
            return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "model", 10, java.util.List.of());
        };
        PlanningResult result = engine(generator).plan(request(2));
        assertThat(result.status()).isEqualTo(PlanningStatus.COMPLETED);
        assertThat(calls).hasSize(2);
        assertThat(calls.get(1).previousPlan()).isNull();
        assertThat(calls.get(1).previousProblems()).contains("结构化结果解析失败：invalid JSON");
        assertThat(result.roundSnapshots().get(0).review().passed()).isFalse();
    }

    @Test
    void maxRoundsReturnsCandidateWithFewestProblems() {
        PlanGenerator generator = (input, events) -> input.round() == 1
                ? new GeneratedPlan(Chapter4ScriptedPlanningPolicy.INCOMPLETE, "round-1", 10, java.util.List.of())
                : new GeneratedPlan(null, "round-2", 10, java.util.List.of("结构化结果解析失败：invalid JSON"));
        PlanningResult result = engine(generator).plan(request(2));
        assertThat(result.status()).isEqualTo(PlanningStatus.MAX_ROUNDS);
        assertThat(result.tripPlan()).isEqualTo(Chapter4ScriptedPlanningPolicy.INCOMPLETE);
        assertThat(result.model()).isEqualTo("round-1");
        assertThat(result.roundSnapshots()).hasSize(2);
        assertThat(result.reason()).contains("已达到最大轮次 2", "返回可用行程中问题最少的第 1 轮");
    }

    @Test
    void hardConstraintFailureIsPassedIntoNextRoundFeedback() {
        java.util.List<PlanGenerationInput> calls = new java.util.ArrayList<>();
        PlanGenerator generator = (input, events) -> {
            calls.add(input);
            return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "model", 10, java.util.List.of());
        };
        TripPlanCheck failing = new TripPlanCheck() {
            @Override public String code() { return "C1"; }
            @Override public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
                return new ConstraintCheckResult("C1", "预算", ConstraintSeverity.HARD, false,
                        java.util.List.of("核算金额超过预算"), java.util.List.of("降低住宿成本"));
            }
        };
        TravelPlanningEngine engine = new TravelPlanningEngine(generator, new BasicContractReview(),
                new TripPlanFormatter(), new TripPlanConstraintReview(java.util.List.of(failing)));
        PlanningResult result = engine.plan(request(2));
        assertThat(result.status()).isEqualTo(PlanningStatus.MAX_ROUNDS);
        assertThat(calls).hasSize(2);
        assertThat(calls.get(1).previousProblems()).singleElement().asString()
                .contains("C1 预算失败", "核算金额超过预算", "降低住宿成本");
        assertThat(result.constraintChecks()).singleElement().satisfies(check -> assertThat(check.passed()).isFalse());
    }

    @Test
    void softFailureStaysInSnapshotAndDoesNotTriggerAnotherRound() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        PlanGenerator generator = (input, events) -> {
            calls.incrementAndGet();
            return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "model", 10, java.util.List.of());
        };
        TripPlanCheck softFailure = new TripPlanCheck() {
            @Override public String code() { return "C5"; }
            @Override public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
                return new ConstraintCheckResult("C5", "路线衔接", ConstraintSeverity.SOFT, false,
                        java.util.List.of("跨区 3 次"), java.util.List.of("减少跨区"));
            }
        };
        PlanningResult result = new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(),
                new TripPlanConstraintReview(java.util.List.of(softFailure))).plan(request(3));
        assertThat(result.status()).isEqualTo(PlanningStatus.COMPLETED);
        assertThat(calls).hasValue(1);
        assertThat(result.roundSnapshots()).singleElement().satisfies(snapshot -> {
            assertThat(snapshot.problems()).isEmpty();
            assertThat(snapshot.feedback()).isEmpty();
            assertThat(snapshot.constraintResults()).singleElement().satisfies(check -> assertThat(check.passed()).isFalse());
            assertThat(snapshot.events()).anyMatch(event -> event.type() == PlanningEventType.PLANNING_FINISHED);
        });
    }

    @Test
    void nextRoundReadsExactlyTheFeedbackStoredInPreviousSnapshot() {
        java.util.List<PlanGenerationInput> inputs = new java.util.ArrayList<>();
        PlanGenerator generator = (input, events) -> {
            inputs.add(input);
            return new GeneratedPlan(input.round() == 1 ? Chapter4ScriptedPlanningPolicy.INCOMPLETE
                    : Chapter4ScriptedPlanningPolicy.COMPLETE, "model", 10, java.util.List.of());
        };
        PlanningResult result = engine(generator).plan(request(2));
        assertThat(inputs.get(1).previousProblems()).isEqualTo(result.roundSnapshots().get(0).feedback());
        assertThat(result.roundSnapshots().get(0).feedback()).isEqualTo(result.roundSnapshots().get(0).problems());
    }

    private TravelPlanningEngine engine(PlanGenerator generator) {
        return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(), new TripPlanConstraintReview(java.util.List.of()));
    }

    private PlanRequest request(int maxRounds) {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化景点", new BigDecimal("600"), maxRounds);
    }
}
