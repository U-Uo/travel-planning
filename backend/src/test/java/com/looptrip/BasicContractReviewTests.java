package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class BasicContractReviewTests {
    private final BasicContractReview review = new BasicContractReview();

    @Test
    void acceptsCompletePlanWithMatchingRequestIdentity() {
        assertThat(review.review(Chapter4ScriptedPlanningPolicy.COMPLETE, request(), List.of()).passed()).isTrue();
    }

    @Test
    void reportsParseFailureAsFeedbackWithoutInventingPlan() {
        BasicReviewResult result = review.review(null, request(), List.of("结构化结果解析失败：invalid JSON"));
        assertThat(result.passed()).isFalse();
        assertThat(result.problems()).containsExactly("结构化结果解析失败：invalid JSON");
    }

    @Test
    void checksOriginDestinationDateAndDaysAgainstOriginalRequest() {
        TripPlan mismatch = new TripPlan("上海", "苏州", LocalDate.parse("2026-11-01"), 2,
                Chapter4ScriptedPlanningPolicy.COMPLETE.flights(), Chapter4ScriptedPlanningPolicy.COMPLETE.dailyPlans());
        assertThat(review.review(mismatch, request(), List.of()).problems())
                .contains("行程出发地必须与原请求一致：北京", "行程目的地必须与原请求一致：杭州",
                        "行程开始日期必须与原请求一致：2026-10-01", "行程天数必须与原请求一致：3");
    }

    @Test
    void reportsDuplicateDatesAndMissingAttraction() {
        DailyPlan first = Chapter4ScriptedPlanningPolicy.COMPLETE.dailyPlans().get(0);
        DailyPlan duplicate = new DailyPlan(first.date(), first.hotel(), first.activities());
        DailyPlan secondWithoutAttraction = new DailyPlan(request().startDate().plusDays(1), first.hotel(), List.of(
                new PlanActivity("午餐", "MEAL", java.time.LocalTime.of(12, 0),
                        java.time.LocalTime.of(13, 0), "西湖区", BigDecimal.ZERO)));
        TripPlan plan = new TripPlan("北京", "杭州", request().startDate(), 3,
                Chapter4ScriptedPlanningPolicy.COMPLETE.flights(), List.of(first, duplicate, secondWithoutAttraction,
                Chapter4ScriptedPlanningPolicy.COMPLETE.dailyPlans().get(2)));
        BasicReviewResult result = review.review(plan, request(), List.of());
        assertThat(result.problems()).anyMatch(problem -> problem.contains("重复日期：2026-10-01"));
        assertThat(result.problems()).anyMatch(problem -> problem.contains("第 2 天缺少景点活动"));
    }

    private PlanRequest request() {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化景点", new BigDecimal("600"), 3);
    }
}
