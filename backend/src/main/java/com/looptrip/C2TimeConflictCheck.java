package com.looptrip;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class C2TimeConflictCheck implements TripPlanCheck {
    @Override public String code() { return "C2"; }

    @Override
    public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
        List<String> evidence = new ArrayList<>();
        boolean passed = true;
        for (DailyPlan day : plan.dailyPlans()) {
            List<PlanActivity> valid = new ArrayList<>();
            for (PlanActivity activity : day.activities()) {
                if (activity.startTime() == null || activity.endTime() == null) {
                    passed = false; evidence.add(day.date() + " 活动“" + activity.name() + "”缺少开始或结束时间");
                } else if (!activity.endTime().isAfter(activity.startTime())) {
                    passed = false; evidence.add(day.date() + " 活动“" + activity.name() + "”结束时间必须晚于开始时间");
                } else valid.add(activity);
            }
            valid.sort(Comparator.comparing(PlanActivity::startTime));
            for (int index = 1; index < valid.size(); index++) {
                PlanActivity previous = valid.get(index - 1);
                PlanActivity current = valid.get(index);
                if (current.startTime().isBefore(previous.endTime())) {
                    passed = false;
                    evidence.add(day.date() + " “" + previous.name() + "”与“" + current.name() + "”时间重叠");
                }
            }
        }
        if (passed) evidence.add("所有同日活动时间有效且互不重叠，相邻活动首尾相接允许通过");
        return new ConstraintCheckResult(code(), "时间冲突", ConstraintSeverity.HARD, passed, evidence,
                passed ? List.of() : List.of("调整活动开始和结束时间，确保结束晚于开始且同日活动不重叠"));
    }
}
