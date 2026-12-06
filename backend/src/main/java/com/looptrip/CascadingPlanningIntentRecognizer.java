package com.looptrip;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

@Component
public class CascadingPlanningIntentRecognizer implements PlanningIntentRecognizer {
    private static final Pattern ROLLBACK_VERSION = Pattern.compile("(?:回滚|恢复|切换)到?\\s*(?:第?\\s*)?(\\d+)\\s*(?:版)?");
    private static final Pattern HAS_NUMBER = Pattern.compile("\\d");
    private final ModelPlanningIntentRecognizer model;

    public CascadingPlanningIntentRecognizer(ModelPlanningIntentRecognizer model) {
        this.model = model;
    }

    @Override
    public PlanningIntent recognize(String utterance) {
        return recognize(utterance, List.of());
    }

    @Override
    public PlanningIntent recognize(String utterance, List<PlanningConversationTurn> conversationHistory) {
        String text = utterance == null ? "" : utterance.strip();
        if (text.isEmpty()) return PlanningIntent.unknown("没有收到可识别的内容。");
        if (isCancellation(text)) {
            return new PlanningIntent(PlanningIntentAction.CANCEL, PlanningIntentSlots.empty(),
                    "我理解成：你想取消当前规划。");
        }
        Matcher rollback = ROLLBACK_VERSION.matcher(text);
        if (rollback.find()) {
            PlanningIntentSlots slots = new PlanningIntentSlots(null, null, List.of(), null, null, null,
                    Integer.parseInt(rollback.group(1)));
            return new PlanningIntent(PlanningIntentAction.ROLLBACK, slots,
                    "我理解成：回滚到版本 " + rollback.group(1) + "。");
        }
        if (text.equals("回滚") || text.contains("还是上一版") || text.equals("上一版") || text.contains("回到上一版")) {
            return new PlanningIntent(PlanningIntentAction.ROLLBACK, PlanningIntentSlots.empty(),
                    "我理解成：回滚到当前版本的前一版。");
        }
        if (!HAS_NUMBER.matcher(text).find() && text.contains("酒店") && text.contains("贵")) {
            return new PlanningIntent(PlanningIntentAction.REVISE_HOTEL_PRICE, PlanningIntentSlots.empty(),
                    "我理解成：你想降低酒店每晚限价，但还没有给出新的金额。");
        }
        if (!HAS_NUMBER.matcher(text).find() && text.contains("贵")) {
            return new PlanningIntent(PlanningIntentAction.REVISE_BUDGET, PlanningIntentSlots.empty(),
                    "我理解成：你想调整总预算，但还没有给出新的金额。");
        }
        return conversationHistory == null || conversationHistory.isEmpty()
                ? model.recognize(text)
                : model.recognize(text, conversationHistory);
    }

    private boolean isCancellation(String text) {
        return text.equals("取消") || text.equals("停") || text.equals("停止")
                || text.equals("算了") || text.equals("算了不弄了")
                || text.equals("不弄了") || text.equals("别规划了");
    }
}
