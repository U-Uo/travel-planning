package com.looptrip;

public record PlanningIntent(PlanningIntentAction action, PlanningIntentSlots slots, String echo) {
    public PlanningIntent {
        action = action == null ? PlanningIntentAction.UNKNOWN : action;
        slots = slots == null ? PlanningIntentSlots.empty() : slots;
        echo = echo == null ? "" : echo.strip();
    }
    public static PlanningIntent unknown(String echo) {
        return new PlanningIntent(PlanningIntentAction.UNKNOWN, PlanningIntentSlots.empty(), echo);
    }
}
