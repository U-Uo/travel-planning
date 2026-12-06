package com.looptrip;

public record PlanningChatResponse(String sessionId, PlanningIntent intent,
                                   PlanningIntentGateDecisionType decision,
                                   String text, Object operationResult) { }
