package com.looptrip;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class C7DailyPaceCheck implements TripPlanCheck {
    private final ConstraintProperties properties;
    public C7DailyPaceCheck(ConstraintProperties properties) { this.properties = properties; }
    @Override public String code() { return "C7"; }

    @Override
    public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
        var pace = properties.getPace();
        List<String> evidence = new ArrayList<>();
        boolean passed = true;
        for (int dayIndex = 0; dayIndex < plan.dailyPlans().size(); dayIndex++) {
            DailyPlan day = plan.dailyPlans().get(dayIndex);
            int attractions = (int) day.activities().stream()
                    .filter(activity -> ActivityTypes.isAttraction(activity.type())).count();
            boolean boundaryDay = dayIndex == 0 || dayIndex == plan.dailyPlans().size() - 1;
            boolean countPassed = attractions <= pace.getMaxAttractionsPerDay()
                    && (boundaryDay || attractions >= pace.getMinAttractionsPerDay());

            long totalMinutes = 0;
            boolean invalidDuration = false;
            for (PlanActivity activity : day.activities()) {
                if (activity.startTime() == null || activity.endTime() == null
                        || !activity.endTime().isAfter(activity.startTime())) invalidDuration = true;
                else totalMinutes += Duration.between(activity.startTime(), activity.endTime()).toMinutes();
            }
            boolean durationPassed = !invalidDuration
                    && totalMinutes <= pace.getMaxActivityHoursPerDay() * 60;
            boolean hasMeal = day.activities().stream().filter(activity -> ActivityTypes.isMeal(activity.type()))
                    .anyMatch(activity -> overlaps(activity.startTime(), activity.endTime(),
                            pace.getMealWindowStart(), pace.getMealWindowEnd()));
            if (!countPassed || !durationPassed || !hasMeal) passed = false;
            evidence.add("%s 景点 %d 个（%s），活动总时长 %d 分钟（上限 %d 小时），%s-%s 有 MEAL=%s%s"
                    .formatted(day.date(), attractions,
                            boundaryDay ? "首末日不检查下限，上限 " + pace.getMaxAttractionsPerDay()
                                    : "建议 " + pace.getMinAttractionsPerDay() + "-" + pace.getMaxAttractionsPerDay(),
                            totalMinutes, pace.getMaxActivityHoursPerDay(), pace.getMealWindowStart(),
                            pace.getMealWindowEnd(), hasMeal,
                            invalidDuration ? "，存在无法计算时长的活动" : ""));
        }
        return new ConstraintCheckResult(code(), "每日节奏", ConstraintSeverity.SOFT, passed, evidence,
                passed ? List.of() : List.of("将普通日景点调整为 " + properties.getPace().getMinAttractionsPerDay()
                        + "-" + properties.getPace().getMaxAttractionsPerDay() + " 个、每日活动控制在 "
                        + properties.getPace().getMaxActivityHoursPerDay() + " 小时内，并在 "
                        + properties.getPace().getMealWindowStart() + "-" + properties.getPace().getMealWindowEnd()
                        + " 安排 MEAL；第一天和最后一天只免除景点数量下限"));
    }

    private boolean overlaps(LocalTime start, LocalTime end, LocalTime windowStart, LocalTime windowEnd) {
        return start != null && end != null && end.isAfter(start)
                && start.isBefore(windowEnd) && end.isAfter(windowStart);
    }
}
