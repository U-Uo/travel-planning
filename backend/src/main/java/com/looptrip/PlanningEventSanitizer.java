package com.looptrip;

import org.springframework.stereotype.Component;

@Component
public class PlanningEventSanitizer {
    private static final java.util.Set<PlanningEventType> PUBLIC_TYPES = java.util.EnumSet.allOf(PlanningEventType.class);

    public PlanningStreamEvent sanitize(PlanningEvent event) {
        if (!PUBLIC_TYPES.contains(event.type())) throw new IllegalArgumentException("事件类型不允许公网推送");
        return new PlanningStreamEvent(event.round(), event.type(), event.message(),
                longValue(event, "elapsedMs"), stringValue(event, "model"),
                booleanValue(event, "passed"), integerValue(event, "problemsCount"),
                stringValue(event, "action"), slotsValue(event), stringValue(event, "echo"),
                stringListValue(event, "includedSections"), droppedSectionsValue(event),
                longValue(event, "estimatedTokens"), longValue(event, "usableBudget"),
                stringValue(event, "preferenceId"), stringValue(event, "preferenceField"),
                stringValue(event, "preferenceContent"), stringValue(event, "preferenceCondition"),
                stringValue(event, "preferenceState"), preferenceConfidence(event),
                stringValue(event, "nodeId"), stringValue(event, "phase"),
                stringValue(event, "outcome"), stringValue(event, "reason"),
                integerValue(event, "resultCount"));
    }

    private Long longValue(PlanningEvent event, String key) {
        Object value = event.details().get(key);
        return value instanceof Number number ? number.longValue() : null;
    }

    private Integer integerValue(PlanningEvent event, String key) {
        Object value = event.details().get(key);
        return value instanceof Number number ? number.intValue() : null;
    }

    private Double doubleValue(PlanningEvent event, String key) {
        Object value = event.details().get(key);
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private Double preferenceConfidence(PlanningEvent event) {
        return switch (event.type()) {
            case PREFERENCE_LEARNED, PREFERENCE_CONFIRMED, PREFERENCE_FORGOTTEN ->
                    doubleValue(event, "confidence");
            default -> null;
        };
    }

    private Boolean booleanValue(PlanningEvent event, String key) {
        Object value = event.details().get(key);
        return value instanceof Boolean result ? result : null;
    }

    private String stringValue(PlanningEvent event, String key) {
        Object value = event.details().get(key);
        return value instanceof String text ? text : null;
    }

    private PlanningIntentSlots slotsValue(PlanningEvent event) {
        Object value = event.details().get("slots");
        return value instanceof PlanningIntentSlots slots ? slots : null;
    }

    private java.util.List<String> stringListValue(PlanningEvent event, String key) {
        Object value = event.details().get(key);
        if (!(value instanceof java.util.List<?> list) || list.stream().anyMatch(item -> !(item instanceof String)))
            return null;
        return list.stream().map(String.class::cast).toList();
    }

    private java.util.List<DroppedContextSection> droppedSectionsValue(PlanningEvent event) {
        Object value = event.details().get("droppedSections");
        if (!(value instanceof java.util.List<?> list)
                || list.stream().anyMatch(item -> !(item instanceof DroppedContextSection))) return null;
        return list.stream().map(DroppedContextSection.class::cast).toList();
    }
}
