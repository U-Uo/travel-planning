package com.looptrip;

import java.time.Instant;

public record PlanningConversationTurn(String userText, boolean confirmed,
                                       PlanningIntentAction action,
                                       PlanningIntentGateDecisionType decision,
                                       String echo, String assistantText,
                                       Instant createdAt) { }
