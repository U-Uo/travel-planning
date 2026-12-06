package com.looptrip;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class C3ClosedDayCheck implements TripPlanCheck {
    private static final Map<DayOfWeek, String> WEEKDAYS = Map.of(
            DayOfWeek.MONDAY, "星期一", DayOfWeek.TUESDAY, "星期二", DayOfWeek.WEDNESDAY, "星期三",
            DayOfWeek.THURSDAY, "星期四", DayOfWeek.FRIDAY, "星期五", DayOfWeek.SATURDAY, "星期六",
            DayOfWeek.SUNDAY, "星期日");
    private final TravelDataService data;

    public C3ClosedDayCheck(TravelDataService data) { this.data = data; }
    @Override public String code() { return "C3"; }

    @Override
    public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
        List<String> evidence = new ArrayList<>();
        boolean passed = true;
        int checked = 0;
        for (DailyPlan day : plan.dailyPlans()) {
            if (day.date() == null) {
                passed = false; evidence.add("每日计划缺少日期，无法比对闭馆日"); continue;
            }
            String weekday = WEEKDAYS.get(day.date().getDayOfWeek());
            for (PlanActivity activity : day.activities()) {
                if (!ActivityTypes.isAttraction(activity.type())) continue;
                checked++;
                var fact = data.resolveAttraction(request.destination(), activity.name());
                if (fact.isEmpty()) {
                    passed = false; evidence.add("景点“" + activity.name() + "”无法在快照中回查闭馆日");
                } else if (fact.get().closingDays().contains(weekday)) {
                    passed = false; evidence.add(day.date() + " 为" + weekday + "，景点“" + fact.get().name() + "”闭馆");
                } else {
                    evidence.add(day.date() + " 为" + weekday + "，景点“" + fact.get().name() + "”不在闭馆日列表中");
                }
            }
        }
        if (checked == 0 && passed) evidence.add("没有景点活动需要检查闭馆日");
        return new ConstraintCheckResult(code(), "景点闭馆日", ConstraintSeverity.HARD, passed, evidence,
                passed ? List.of() : List.of("将闭馆景点调整到开放日期，且只使用快照中可回查的景点名称"));
    }
}
