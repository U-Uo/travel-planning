package com.looptrip;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class RevisionPolicy {
    public RevisionDecision review(PlanRequest current, RevisionRequest revision) {
        if (revision == null) return RevisionDecision.rejected("续修请求不能为空");
        if (changed(revision.origin(), current.origin())) return RevisionDecision.rejected("续修不能修改出发地");
        if (changed(revision.destination(), current.destination())) return RevisionDecision.rejected("续修不能修改目的地");
        if (revision.startDate() != null && !revision.startDate().equals(current.startDate()))
            return RevisionDecision.rejected("续修不能修改开始日期");
        if (revision.days() != null && revision.days() != current.days())
            return RevisionDecision.rejected("续修不能修改天数");

        List<String> mustVisit = revision.mustVisit() == null ? current.mustVisit() : normalize(revision.mustVisit());
        if (!new LinkedHashSet<>(mustVisit).containsAll(current.mustVisit()))
            return RevisionDecision.rejected("必去景点只能增加，不能删除已有项目");

        BigDecimal budget = revision.budget() == null ? current.budget() : revision.budget();
        BigDecimal hotel = revision.maxHotelPrice() == null ? current.maxNightlyPrice() : revision.maxHotelPrice();
        String preferences = revision.preferences() == null ? current.preferences() : revision.preferences();
        int maxRounds = revision.maxRounds() == null ? current.maxRounds() : revision.maxRounds();
        if (budget == null || budget.signum() <= 0) return RevisionDecision.rejected("预算必须大于 0");
        if (hotel == null || hotel.signum() < 0) return RevisionDecision.rejected("酒店每晚限价必须大于等于 0");
        if (maxRounds < 1 || maxRounds > 5) return RevisionDecision.rejected("最大轮次必须在 1 到 5 之间");

        PlanRequest revised = new PlanRequest(current.origin(), current.destination(), current.startDate(), current.days(),
                budget, preferences, hotel, maxRounds, mustVisit);
        Map<String, PlanningRequestDiff.Change> changes = new LinkedHashMap<>();
        addChange(changes, "budget", current.budget(), budget);
        addChange(changes, "maxHotelPrice", current.maxNightlyPrice(), hotel);
        addChange(changes, "preferences", current.preferences(), preferences);
        addChange(changes, "maxRounds", current.maxRounds(), maxRounds);
        addChange(changes, "mustVisit", current.mustVisit(), mustVisit);
        return new RevisionDecision(true, "续修请求已接受", "将在上一版基础上继续修订",
                revised, new PlanningRequestDiff(changes));
    }

    private boolean changed(String proposed, String current) {
        return proposed != null && !proposed.strip().equals(current);
    }

    private List<String> normalize(List<String> values) {
        return values.stream().filter(value -> value != null && !value.isBlank())
                .map(String::strip).distinct().toList();
    }

    private void addChange(Map<String, PlanningRequestDiff.Change> changes, String name, Object before, Object after) {
        if (!java.util.Objects.equals(before, after)) changes.put(name, new PlanningRequestDiff.Change(before, after));
    }
}
