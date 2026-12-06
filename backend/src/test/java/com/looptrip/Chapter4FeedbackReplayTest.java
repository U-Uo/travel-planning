package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class Chapter4FeedbackReplayTest {
    @Test
    void success() {
        var policy = new Chapter4ScriptedPlanningPolicy(Chapter4ScriptedPlanningPolicy.Scenario.SUCCESS);
        PlanningResult result = engine(policy).plan(request(3));
        printEvents("success", result);
        assertThat(result.status()).isEqualTo(PlanningStatus.COMPLETED);
        assertThat(result.roundsUsed()).isEqualTo(1);
        assertThat(policy.calls()).hasSize(1);
        assertThat(result.roundSnapshots()).singleElement().satisfies(snapshot -> assertThat(snapshot.review().passed()).isTrue());
    }

    @Test
    void feedback() {
        var policy = new Chapter4ScriptedPlanningPolicy(Chapter4ScriptedPlanningPolicy.Scenario.FEEDBACK);
        PlanningResult result = engine(policy).plan(request(3));
        boolean received = policy.feedbackAcceptedInRound(2);
        printEvents("feedback", result);
        System.out.println("第 2 轮收到上一轮反馈 = " + received);
        assertThat(result.status()).isEqualTo(PlanningStatus.COMPLETED);
        assertThat(result.roundsUsed()).isEqualTo(2);
        assertThat(policy.calls()).hasSize(2);
        assertThat(policy.calls().get(1).originalRequest()).isEqualTo(request(3));
        assertThat(policy.calls().get(1).previousPlan()).isEqualTo(Chapter4ScriptedPlanningPolicy.INCOMPLETE);
        assertThat(policy.calls().get(1).previousProblems()).anyMatch(problem -> problem.contains("第 3 天"));
        assertThat(result.roundSnapshots()).extracting(snapshot -> snapshot.review().passed()).containsExactly(false, true);
        assertThat(received).isTrue();
    }

    @Test
    void noFeedback() {
        var policy = new Chapter4ScriptedPlanningPolicy(Chapter4ScriptedPlanningPolicy.Scenario.NO_FEEDBACK);
        PlanningResult result = engine(policy).plan(request(2));
        boolean received = policy.feedbackAcceptedInRound(2);
        printEvents("no-feedback", result);
        System.out.println("第 2 轮收到上一轮反馈 = " + received);
        assertThat(result.status()).isEqualTo(PlanningStatus.MAX_ROUNDS);
        assertThat(result.roundsUsed()).isEqualTo(2);
        assertThat(result.roundSnapshots()).hasSize(2).allSatisfy(snapshot -> {
            assertThat(snapshot.review().passed()).isFalse();
            assertThat(snapshot.review().problems()).anyMatch(problem -> problem.contains("第 3 天"));
        });
        assertThat(policy.calls().get(1).previousProblems()).anyMatch(problem -> problem.contains("第 3 天"));
        assertThat(received).isFalse();
    }

    @Test
    void maxRounds() {
        var policy = new Chapter4ScriptedPlanningPolicy(Chapter4ScriptedPlanningPolicy.Scenario.MAX_ROUNDS);
        PlanningResult result = engine(policy).plan(request(1));
        printEvents("max-rounds", result);
        assertThat(result.status()).isEqualTo(PlanningStatus.MAX_ROUNDS);
        assertThat(result.roundsUsed()).isEqualTo(1);
        assertThat(policy.calls()).hasSize(1);
        assertThat(result.tripPlan()).isEqualTo(Chapter4ScriptedPlanningPolicy.INCOMPLETE);
        assertThat(result.problems()).anyMatch(problem -> problem.contains("第 3 天"));
    }

    private TravelPlanningEngine engine(PlanGenerator generator) { return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(), new TripPlanConstraintReview(java.util.List.of())); }
    private PlanRequest request(int maxRounds) {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化景点", new BigDecimal("600"), maxRounds);
    }
    private void printEvents(String scenario, PlanningResult result) {
        System.out.println("场景=" + scenario + " 状态=" + result.status() + " 轮次=" + result.roundsUsed());
        result.events().stream().filter(event -> event.type() != PlanningEventType.ROUND_STARTED)
                .forEach(event -> System.out.println("第" + event.round() + "轮 " + event.type() + " " + event.message()));
    }
}
