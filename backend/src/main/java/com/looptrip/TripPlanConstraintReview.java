package com.looptrip;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class TripPlanConstraintReview {
    private final List<TripPlanCheck> checks;

    public TripPlanConstraintReview(List<TripPlanCheck> checks) {
        this.checks = checks.stream().sorted(Comparator.comparing(TripPlanCheck::code)).toList();
    }

    public ConstraintReviewResult review(PlanRequest request, TripPlan plan) {
        List<ConstraintCheckResult> results = new ArrayList<>();
        for (TripPlanCheck check : checks) {
            try {
                results.add(check.check(request, plan));
            } catch (RuntimeException exception) {
                results.add(new ConstraintCheckResult(check.code(), "检查执行异常", ConstraintSeverity.HARD, false,
                        List.of(check.code() + " 执行失败：" + safeMessage(exception)),
                        List.of("修正该检查所需的行程字段或服务配置后重新规划")));
            }
        }
        List<String> feedback = new ArrayList<>();
        for (ConstraintCheckResult result : results) {
            if (result.passed() || result.severity() == ConstraintSeverity.SOFT) continue;
            feedback.add(result.code() + " " + result.name() + "失败。证据："
                    + String.join("；", result.evidence()) + "。修改建议：" + String.join("；", result.suggestions()));
        }
        boolean hardPassed = results.stream()
                .filter(result -> result.severity() == ConstraintSeverity.HARD)
                .allMatch(ConstraintCheckResult::passed);
        return new ConstraintReviewResult(hardPassed, results, feedback);
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }
}
