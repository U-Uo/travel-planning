package com.looptrip;

public record RevisionDecision(boolean accepted, String reason, String suggestion,
                               PlanRequest revisedRequest, PlanningRequestDiff diff) {
    public static RevisionDecision rejected(String reason) {
        return new RevisionDecision(false, reason, "请开新会话提交这类变更", null,
                new PlanningRequestDiff(java.util.Map.of()));
    }
}
