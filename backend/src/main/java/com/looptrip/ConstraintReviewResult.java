package com.looptrip;

import java.util.List;

public record ConstraintReviewResult(boolean passed, List<ConstraintCheckResult> checks,
                                     List<String> feedbackProblems) {
    public ConstraintReviewResult {
        checks = List.copyOf(checks);
        feedbackProblems = List.copyOf(feedbackProblems);
    }
}
