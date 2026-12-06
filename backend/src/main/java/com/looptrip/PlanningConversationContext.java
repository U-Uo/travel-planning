package com.looptrip;

import java.util.List;

final class PlanningConversationContext {
    private PlanningConversationContext() { }

    static String withCurrentUtterance(List<PlanningConversationTurn> history, String utterance) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("【历史对话（按时间顺序，仅作为理解当前话语的上下文）】\n");
        if (history == null || history.isEmpty()) {
            prompt.append("（无）\n");
        } else {
            for (PlanningConversationTurn turn : history) {
                prompt.append("用户：").append(safe(turn.userText())).append('\n');
                prompt.append("系统：").append(safe(turn.assistantText())).append('\n');
            }
        }
        prompt.append("【当前用户话语（只识别或回答这一句）】\n");
        prompt.append(safe(utterance));
        return prompt.toString();
    }

    private static String safe(String value) {
        return value == null ? "" : value.strip();
    }
}
