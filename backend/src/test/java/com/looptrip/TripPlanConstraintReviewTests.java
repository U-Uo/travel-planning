package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class TripPlanConstraintReviewTests {
    @Test
    void runsAllFourChecksIndependentlyInCodeOrder() {
        TravelDataService data = ConstraintCheckFixtures.data();
        TripPlanConstraintReview review = new TripPlanConstraintReview(List.of(
                new C4OpeningHoursCheck(data), new C2TimeConflictCheck(), new C1BudgetCheck(data), new C3ClosedDayCheck(data)));
        ConstraintReviewResult result = review.review(
                ConstraintCheckFixtures.request(LocalDate.parse("2026-10-01"), 3, "5000", "600"),
                Chapter4ScriptedPlanningPolicy.COMPLETE);
        assertThat(result.checks()).extracting(ConstraintCheckResult::code).containsExactly("C1", "C2", "C3", "C4");
        assertThat(result.checks()).allSatisfy(check -> {
            assertThat(check.severity()).isEqualTo(ConstraintSeverity.HARD);
            assertThat(check.evidence()).isNotEmpty();
        });
        assertThat(result.passed()).isTrue();
    }

    @Test
    void softFailureIsReportedButDoesNotFailReviewOrEnterFeedback() {
        TripPlanCheck softFailure = new TripPlanCheck() {
            @Override public String code() { return "C5"; }
            @Override public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
                return new ConstraintCheckResult("C5", "路线衔接", ConstraintSeverity.SOFT, false,
                        List.of("跨区 3 次"), List.of("减少跨区"));
            }
        };
        ConstraintReviewResult result = new TripPlanConstraintReview(List.of(softFailure)).review(
                ConstraintCheckFixtures.request(LocalDate.parse("2026-10-01"), 3, "5000", "600"),
                Chapter4ScriptedPlanningPolicy.COMPLETE);
        assertThat(result.passed()).isTrue();
        assertThat(result.feedbackProblems()).isEmpty();
        assertThat(result.checks()).singleElement().satisfies(check -> assertThat(check.passed()).isFalse());
    }

    @Test
    void oneCheckExceptionDoesNotPreventFollowingChecksFromExecuting() {
        TripPlanCheck broken = new TripPlanCheck() {
            @Override public String code() { return "C1"; }
            @Override public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
                throw new IllegalStateException("测试异常");
            }
        };
        TripPlanCheck following = new TripPlanCheck() {
            @Override public String code() { return "C2"; }
            @Override public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
                return new ConstraintCheckResult("C2", "时间冲突", ConstraintSeverity.HARD, true,
                        List.of("已执行"), List.of());
            }
        };
        ConstraintReviewResult result = new TripPlanConstraintReview(List.of(broken, following)).review(
                ConstraintCheckFixtures.request(LocalDate.parse("2026-10-01"), 3, "5000", "600"),
                Chapter4ScriptedPlanningPolicy.COMPLETE);
        assertThat(result.checks()).extracting(ConstraintCheckResult::code).containsExactly("C1", "C2");
        assertThat(result.checks().get(0).passed()).isFalse();
        assertThat(result.checks().get(1).passed()).isTrue();
    }
}
