package com.looptrip;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class C4OpeningHoursCheck implements TripPlanCheck {
    private final TravelDataService data;

    public C4OpeningHoursCheck(TravelDataService data) { this.data = data; }
    @Override public String code() { return "C4"; }

    @Override
    public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
        List<String> evidence = new ArrayList<>();
        boolean passed = true;
        int checked = 0;
        for (DailyPlan day : plan.dailyPlans()) {
            for (PlanActivity activity : day.activities()) {
                if (!ActivityTypes.isAttraction(activity.type())) continue;
                checked++;
                var fact = data.resolveAttraction(request.destination(), activity.name());
                if (fact.isEmpty()) {
                    passed = false; evidence.add("景点“" + activity.name() + "”无法在快照中回查营业时间");
                    continue;
                }
                int[] hours = parseRange(fact.get().openingTime());
                if (hours == null || activity.startTime() == null || activity.endTime() == null) {
                    passed = false; evidence.add("景点“" + activity.name() + "”缺少可比较的活动或营业时间");
                    continue;
                }
                int start = minutes(activity.startTime());
                int end = minutes(activity.endTime());
                if (start < hours[0] || end > hours[1] || end <= start) {
                    passed = false;
                    evidence.add(day.date() + " “" + activity.name() + "”安排 " + activity.startTime() + "-" + activity.endTime()
                            + "，未完整落在营业时间 " + fact.get().openingTime() + " 内");
                } else {
                    evidence.add(day.date() + " “" + activity.name() + "”完整落在营业时间 " + fact.get().openingTime() + " 内");
                }
            }
        }
        if (checked == 0) evidence.add("没有景点活动需要检查营业时间；餐饮和交通活动已跳过");
        return new ConstraintCheckResult(code(), "景点营业时间", ConstraintSeverity.HARD, passed, evidence,
                passed ? List.of() : List.of("调整景点活动时间，使开始和结束都位于快照营业时间内"));
    }

    private int[] parseRange(String value) {
        if (value == null || !value.matches("\\d{2}:\\d{2}-\\d{2}:\\d{2}")) return null;
        String[] parts = value.split("-");
        try { return new int[]{parseMinutes(parts[0]), parseMinutes(parts[1])}; }
        catch (RuntimeException exception) { return null; }
    }

    private int parseMinutes(String value) {
        if (value.equals("24:00")) return 24 * 60;
        return minutes(LocalTime.parse(value));
    }

    private int minutes(LocalTime value) { return value.getHour() * 60 + value.getMinute(); }
}
