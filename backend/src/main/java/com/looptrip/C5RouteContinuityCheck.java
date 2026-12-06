package com.looptrip;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class C5RouteContinuityCheck implements TripPlanCheck {
    private final ConstraintProperties properties;
    public C5RouteContinuityCheck(ConstraintProperties properties) { this.properties = properties; }
    @Override public String code() { return "C5"; }

    @Override
    public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
        int maxCrossings = properties.getRoute().getMaxCrossAreaPerDay();
        long minimumGap = properties.getRoute().getMinCrossAreaGapMinutes();
        List<String> evidence = new ArrayList<>();
        boolean passed = true;
        for (DailyPlan day : plan.dailyPlans()) {
            List<PlanActivity> activities = day.activities();
            List<PlanActivity> nonTransfers = activities.stream()
                    .filter(activity -> !ActivityTypes.isTransfer(activity.type())).toList();
            int crossings = 0;
            for (int i = 1; i < nonTransfers.size(); i++) {
                if (differentArea(nonTransfers.get(i - 1), nonTransfers.get(i))) crossings++;
            }
            evidence.add("%s 跨区 %d 次（建议最多 %d 次）".formatted(day.date(), crossings, maxCrossings));
            if (crossings > maxCrossings) passed = false;

            for (int i = 1; i < activities.size(); i++) {
                PlanActivity previous = activities.get(i - 1);
                PlanActivity current = activities.get(i);
                if (!differentArea(previous, current)
                        || ActivityTypes.isTransfer(previous.type())
                        || ActivityTypes.isTransfer(current.type())) continue;
                if (previous.endTime() == null || current.startTime() == null) {
                    passed = false;
                    evidence.add("%s “%s”到“%s”跨区且缺少可核对的衔接时间，也没有 TRANSFER 活动"
                            .formatted(day.date(), previous.name(), current.name()));
                    continue;
                }
                long gap = Duration.between(previous.endTime(), current.startTime()).toMinutes();
                evidence.add("%s “%s”到“%s”跨区间隔 %d 分钟"
                        .formatted(day.date(), previous.name(), current.name(), gap));
                if (gap < minimumGap) passed = false;
            }
        }
        return new ConstraintCheckResult(code(), "路线衔接", ConstraintSeverity.SOFT, passed, evidence,
                passed ? List.of() : List.of("减少单日跨区次数，或在相邻跨区的非交通活动间至少预留 "
                        + minimumGap + " 分钟；已明确安排交通时加入 TRANSFER 活动"));
    }

    private boolean differentArea(PlanActivity left, PlanActivity right) {
        String leftArea = normalizeArea(left.area());
        String rightArea = normalizeArea(right.area());
        return !leftArea.isEmpty() && !rightArea.isEmpty() && !leftArea.equals(rightArea);
    }

    private String normalizeArea(String area) {
        return area == null ? "" : area.strip().replaceAll("\\s+", "");
    }
}
