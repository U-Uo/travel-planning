package com.looptrip;

public record PlanningStreamEvent(int round, PlanningEventType type, String message,
                                  Long elapsedMs, String model, Boolean passed, Integer problemsCount,
                                  String action, PlanningIntentSlots slots, String echo,
                                  java.util.List<String> includedSections,
                                  java.util.List<DroppedContextSection> droppedSections,
                                  Long estimatedTokens, Long usableBudget,
                                  String preferenceId, String preferenceField,
                                  String preferenceContent, String preferenceCondition,
                                  String preferenceState, Double confidence,
                                  String nodeId, String phase, String outcome,
                                  String reason, Integer resultCount) {
    public PlanningStreamEvent {
        includedSections = includedSections == null ? null : java.util.List.copyOf(includedSections);
        droppedSections = droppedSections == null ? null : java.util.List.copyOf(droppedSections);
    }

    public PlanningStreamEvent(int round, PlanningEventType type, String message,
                               Long elapsedMs, String model, Boolean passed, Integer problemsCount) {
        this(round, type, message, elapsedMs, model, passed, problemsCount,
                null, null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null, null);
    }
}
