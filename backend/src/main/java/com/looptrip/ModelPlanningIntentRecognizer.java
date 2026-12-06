package com.looptrip;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

@Component
class ModelPlanningIntentRecognizer {
    private static final String SYSTEM_PROMPT = """
            识别用户对现有旅行规划的单句意图。只返回符合 PlanningIntentModelOutput 的 JSON。
            action 只能是 REVISE_BUDGET、REVISE_HOTEL_PRICE、ADD_MUST_VISIT、ADJUST_PACE、
            CANCEL、ROLLBACK、NEW_SESSION、ASK_QUESTION、UNKNOWN。
            slots 只允许 budget、maxHotelPrice、mustVisit、pacePreference、destination、question、version。
            budget 和 maxHotelPrice 使用整数，mustVisit 使用字符串数组，version 使用正整数。
            用户没有明确给出数值时不要猜测；保留对应动作并省略槽位。
            修改目的地属于 NEW_SESSION，旅行事实问句属于 ASK_QUESTION。
            echo 用一句话说明你理解的动作，不输出置信度。
            """;

    private final ChatClient chatClient;

    ModelPlanningIntentRecognizer(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    PlanningIntent recognize(String utterance) {
        return recognize(utterance, List.of());
    }

    PlanningIntent recognize(String utterance, List<PlanningConversationTurn> conversationHistory) {
        try {
            PlanningIntentModelOutput output = chatClient.prompt().system(SYSTEM_PROMPT)
                    .user(PlanningConversationContext.withCurrentUtterance(conversationHistory, utterance))
                    .call().entity(PlanningIntentModelOutput.class);
            return validate(output);
        } catch (RuntimeException exception) {
            return PlanningIntent.unknown("意图识别失败，请换一种更具体的说法。");
        }
    }

    static PlanningIntent validate(PlanningIntentModelOutput output) {
        if (output == null) return PlanningIntent.unknown("未识别出可执行意图。");
        PlanningIntentAction action = PlanningIntentAction.safeValueOf(output.action());
        if (action == PlanningIntentAction.UNKNOWN && !"UNKNOWN".equalsIgnoreCase(output.action())) {
            return PlanningIntent.unknown("未识别出支持的动作。");
        }
        Map<String, Object> values = output.slots() == null ? Map.of() : output.slots();
        try {
            BigDecimal budget = integer(values, "budget", false);
            BigDecimal hotel = integer(values, "maxHotelPrice", true);
            Integer version = integerValue(values, "version", false);
            List<String> mustVisit = strings(values, "mustVisit");
            String pace = string(values, "pacePreference");
            String destination = string(values, "destination");
            String question = string(values, "question");
            PlanningIntentSlots slots = new PlanningIntentSlots(
                    budget, hotel, mustVisit, pace, destination, question, version);
            return new PlanningIntent(action, slots, output.echo());
        } catch (IllegalArgumentException exception) {
            return PlanningIntent.unknown("识别结果中的槽位类型不正确。");
        }
    }

    private static BigDecimal integer(Map<String, Object> values, String key, boolean allowZero) {
        Integer value = integerValue(values, key, allowZero);
        return value == null ? null : BigDecimal.valueOf(value);
    }

    private static Integer integerValue(Map<String, Object> values, String key, boolean allowZero) {
        if (!values.containsKey(key) || values.get(key) == null) return null;
        Object raw = values.get(key);
        if (!(raw instanceof Number number)) throw new IllegalArgumentException(key);
        double decimal = number.doubleValue();
        if (!Double.isFinite(decimal) || decimal != Math.rint(decimal)
                || (allowZero ? decimal < 0 : decimal <= 0) || decimal > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key);
        }
        return (int) decimal;
    }

    private static List<String> strings(Map<String, Object> values, String key) {
        if (!values.containsKey(key) || values.get(key) == null) return List.of();
        if (!(values.get(key) instanceof List<?> raw)) throw new IllegalArgumentException(key);
        List<String> result = new ArrayList<>();
        for (Object item : raw) {
            if (!(item instanceof String text)) throw new IllegalArgumentException(key);
            if (!text.isBlank()) result.add(text.strip());
        }
        return List.copyOf(result);
    }

    private static String string(Map<String, Object> values, String key) {
        if (!values.containsKey(key) || values.get(key) == null) return null;
        if (!(values.get(key) instanceof String text)) throw new IllegalArgumentException(key);
        return text.strip();
    }
}
