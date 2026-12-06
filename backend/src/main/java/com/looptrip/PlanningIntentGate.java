package com.looptrip;

import org.springframework.stereotype.Component;

@Component
public class PlanningIntentGate {
    public PlanningIntentGateDecision decide(PlanningIntent intent, PlanRequest current,
                                             Integer activeVersion, boolean confirmed) {
        if (intent.action() == PlanningIntentAction.UNKNOWN) {
            return clarify("我还没理解你想做什么，请换一种更具体的说法。");
        }
        String missingQuestion = missingSlotQuestion(intent);
        if (missingQuestion != null) return clarify(missingQuestion);
        if (intent.action() == PlanningIntentAction.ROLLBACK
                && intent.slots().version() == null
                && (activeVersion == null || activeVersion <= 1)) {
            return clarify("当前没有上一版可回滚，请明确选择已有版本。");
        }
        if (intent.action().requiresConfirmation() && !confirmed) {
            return new PlanningIntentGateDecision(PlanningIntentGateDecisionType.AWAITING_CONFIRMATION,
                    confirmationEcho(intent, current));
        }
        if (!intent.action().dispatchesOperation()) {
            return new PlanningIntentGateDecision(PlanningIntentGateDecisionType.SUGGEST_NEW_SESSION,
                    "我理解成：你想把目的地改为“" + intent.slots().destination()
                            + "”。现有行程已不适合作为修改基础，请开启新会话。");
        }
        return new PlanningIntentGateDecision(PlanningIntentGateDecisionType.DIRECT_EXECUTION,
                intent.echo());
    }

    private PlanningIntentGateDecision clarify(String text) {
        return new PlanningIntentGateDecision(PlanningIntentGateDecisionType.CLARIFICATION, text);
    }

    private String missingSlotQuestion(PlanningIntent intent) {
        PlanningIntentSlots slots = intent.slots();
        return switch (intent.action()) {
            case REVISE_BUDGET -> slots.budget() == null ? "你希望把总预算调整到多少元？" : null;
            case REVISE_HOTEL_PRICE -> slots.maxHotelPrice() == null
                    ? "你希望把酒店每晚限价调整到多少元？" : null;
            case ADD_MUST_VISIT -> slots.mustVisit().isEmpty() ? "你希望增加哪个必去景点？" : null;
            case ADJUST_PACE -> blank(slots.pacePreference()) ? "你希望把行程节奏调整成什么样？" : null;
            case NEW_SESSION -> blank(slots.destination()) ? "你希望改去哪个目的地？" : null;
            case ASK_QUESTION -> blank(slots.question()) ? "你具体想了解哪个旅行问题？" : null;
            default -> null;
        };
    }

    private String confirmationEcho(PlanningIntent intent, PlanRequest current) {
        PlanningIntentSlots slots = intent.slots();
        return switch (intent.action()) {
            case REVISE_BUDGET -> "我理解成：把总预算从 " + current.budget() + " 元调整到 "
                    + slots.budget() + " 元，其他不变。这就开始改？";
            case REVISE_HOTEL_PRICE -> "我理解成：把酒店每晚限价从 " + current.maxNightlyPrice()
                    + " 元调整到 " + slots.maxHotelPrice() + " 元，其他不变。这就开始改？";
            case ADD_MUST_VISIT -> "我理解成：增加必去景点“"
                    + String.join("、", slots.mustVisit()) + "”，其他不变。这就开始改？";
            case ADJUST_PACE -> "我理解成：把行程节奏调整为“"
                    + slots.pacePreference() + "”，其他不变。这就开始改？";
            case CANCEL -> "我理解成：终止当前规划，正在执行的这一轮完成后停止。这就取消？";
            default -> intent.echo();
        };
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }
}
