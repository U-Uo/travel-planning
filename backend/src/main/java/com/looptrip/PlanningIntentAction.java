package com.looptrip;

public enum PlanningIntentAction {
    REVISE_BUDGET(true, true, true),
    REVISE_HOTEL_PRICE(true, true, true),
    ADD_MUST_VISIT(true, true, true),
    ADJUST_PACE(true, true, true),
    CANCEL(false, true, true),
    ROLLBACK(false, false, true),
    NEW_SESSION(true, false, false),
    ASK_QUESTION(true, false, true),
    UNKNOWN(false, false, false);

    private final boolean requiresSlots;
    private final boolean requiresConfirmation;
    private final boolean dispatchesOperation;

    PlanningIntentAction(boolean requiresSlots, boolean requiresConfirmation, boolean dispatchesOperation) {
        this.requiresSlots = requiresSlots;
        this.requiresConfirmation = requiresConfirmation;
        this.dispatchesOperation = dispatchesOperation;
    }

    public boolean requiresSlots() { return requiresSlots; }
    public boolean requiresConfirmation() { return requiresConfirmation; }
    public boolean dispatchesOperation() { return dispatchesOperation; }

    public static PlanningIntentAction safeValueOf(String value) {
        if (value == null) return UNKNOWN;
        try { return valueOf(value.strip().toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException exception) { return UNKNOWN; }
    }
}
