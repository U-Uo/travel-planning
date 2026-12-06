package com.looptrip;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class C6MustVisitCheck implements TripPlanCheck {
    private final TravelDataService data;

    public C6MustVisitCheck(TravelDataService data) {
        this.data = data;
    }

    @Override public String code() { return "C6"; }

    @Override
    public ConstraintCheckResult check(PlanRequest request, TripPlan plan) {
        List<String> attractionNames = plan.dailyPlans().stream()
                .flatMap(day -> day.activities().stream())
                .filter(activity -> ActivityTypes.isAttraction(activity.type()))
                .map(PlanActivity::name).filter(name -> name != null && !name.isBlank()).toList();
        List<String> missing = new ArrayList<>();
        List<String> evidence = new ArrayList<>();
        for (String required : request.mustVisit()) {
            var requiredFact = data.resolveAttraction(request.destination(), required);
            String matched = attractionNames.stream()
                    .filter(actual -> requiredFact.isPresent()
                            && data.resolveAttraction(request.destination(), actual)
                            .map(actualFact -> actualFact.id().equals(requiredFact.get().id()))
                            .orElse(false))
                    .findFirst().orElse(null);
            if (matched == null) missing.add(required);
            else evidence.add("必去景点“%s”已匹配 ATTRACTION 活动“%s”".formatted(required, matched));
        }
        if (request.mustVisit().isEmpty()) evidence.add("用户未指定必去景点");
        if (!missing.isEmpty()) evidence.add("未出现在 ATTRACTION 活动中的必去景点：" + String.join("、", missing));
        return new ConstraintCheckResult(code(), "必去景点", ConstraintSeverity.HARD, missing.isEmpty(), evidence,
                missing.isEmpty() ? List.of() : List.of("将必去景点加入 ATTRACTION 活动：" + String.join("、", missing)));
    }

}
