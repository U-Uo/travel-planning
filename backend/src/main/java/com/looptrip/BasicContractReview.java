package com.looptrip;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class BasicContractReview {
    public BasicReviewResult review(TripPlan plan, PlanRequest request, List<String> generationProblems) {
        List<String> problems = new ArrayList<>(generationProblems);
        if (plan == null) {
            if (problems.isEmpty()) problems.add("本轮未生成可解析的结构化 TripPlan");
            return new BasicReviewResult(false, problems);
        }
        if (!sameText(plan.origin(), request.origin())) problems.add("行程出发地必须与原请求一致：" + request.origin());
        if (!sameText(plan.destination(), request.destination())) problems.add("行程目的地必须与原请求一致：" + request.destination());
        if (!request.startDate().equals(plan.startDate())) problems.add("行程开始日期必须与原请求一致：" + request.startDate());
        if (plan.days() != request.days()) problems.add("行程天数必须与原请求一致：" + request.days());
        if (plan.flights() == null || plan.flights().outbound() == null) problems.add("缺少去程航班");
        if (plan.flights() == null || plan.flights().returnFlight() == null) problems.add("缺少返程航班");

        Map<LocalDate, DailyPlan> daysByDate = new HashMap<>();
        Map<LocalDate, Integer> dateCounts = new HashMap<>();
        for (DailyPlan day : plan.dailyPlans()) {
            if (day.date() != null) {
                daysByDate.putIfAbsent(day.date(), day);
                dateCounts.merge(day.date(), 1, Integer::sum);
            }
        }
        dateCounts.forEach((date, count) -> {
            if (count > 1) problems.add("每日计划存在重复日期：" + date + "（" + count + " 条）");
        });
        if (plan.dailyPlans().stream().anyMatch(day -> day.date() == null)) {
            problems.add("每日计划存在缺少日期的记录");
        }
        for (int offset = 0; offset < request.days(); offset++) {
            LocalDate expectedDate = request.startDate().plusDays(offset);
            DailyPlan day = daysByDate.get(expectedDate);
            if (day == null) {
                problems.add("缺少第 " + (offset + 1) + " 天（" + expectedDate + "）的计划");
                continue;
            }
            if (day.hotel() == null || !hasText(day.hotel().name())) problems.add("第 " + (offset + 1) + " 天缺少酒店名称");
            if (day.activities().isEmpty()) {
                problems.add("第 " + (offset + 1) + " 天缺少活动");
            } else {
                for (PlanActivity activity : day.activities()) {
                    if (!hasText(activity.name())) problems.add("第 " + (offset + 1) + " 天存在缺少名称的活动");
                }
                if (day.activities().stream().noneMatch(activity -> ActivityTypes.isAttraction(activity.type()))) {
                    problems.add("第 " + (offset + 1) + " 天缺少景点活动");
                }
            }
        }
        if (plan.dailyPlans().size() != request.days()) problems.add("每日计划数量必须与原请求天数一致：" + request.days());
        return new BasicReviewResult(problems.isEmpty(), problems);
    }

    private boolean sameText(String actual, String expected) {
        return actual != null && expected != null && actual.strip().equals(expected.strip());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
