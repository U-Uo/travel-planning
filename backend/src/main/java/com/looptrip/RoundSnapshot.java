package com.looptrip;

import java.util.List;

public record RoundSnapshot(PlanRequest originalRequest, int round, PlanGenerationInput generationInput,
                            TripPlan tripPlan, String renderedMarkdown, List<String> problems,
                            List<ConstraintCheckResult> constraintResults, List<String> feedback,
                            String model, long elapsedMs, List<PlanningEvent> events,
                            long estimatedTokens, long roundElapsedMs) {
    public RoundSnapshot {
        problems = List.copyOf(problems);
        constraintResults = List.copyOf(constraintResults);
        feedback = List.copyOf(feedback);
        events = List.copyOf(events);
    }

    public boolean passed() { return problems.isEmpty(); }

    // 保留现有 Java 调用方的只读兼容入口，数据仍来自快照字段。
    public BasicReviewResult review() { return new BasicReviewResult(passed(), problems); }
    public List<String> feedbackProblems() { return feedback; }
    public List<ConstraintCheckResult> constraintChecks() { return constraintResults; }

    public RoundSnapshot(PlanRequest originalRequest, int round, PlanGenerationInput generationInput,
                         TripPlan tripPlan, String renderedMarkdown, List<String> problems,
                         List<ConstraintCheckResult> constraintResults, List<String> feedback,
                         String model, long elapsedMs, List<PlanningEvent> events) {
        this(originalRequest, round, generationInput, tripPlan, renderedMarkdown, problems, constraintResults,
                feedback, model, elapsedMs, events, 0, elapsedMs);
    }
}
