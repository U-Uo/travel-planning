package com.looptrip;

import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public final class ContextAssembler {
    static final String FIXED_INSTRUCTION = """
            ### SECTION:INSTRUCTION
            你是一名旅行规划师。必须返回符合 TripPlan 类型的结构化结果，不要寒暄。
            航班、酒店、景点和天气的价格与时间只能来自工具返回，不得用模型记忆、常识或相似城市补造事实。
            工具返回空列表时必须明确说明“该城市/日期暂无数据”，不得填入默认值或预设行程。
            保留工具返回的航班号、酒店名称和景点名称原文；价格可以保留工具原值，但不要生成总花费字段。
            活动 type 只能使用 ATTRACTION、MEAL 或 TRANSFER。
            """;

    private static final double SAFETY_RESERVE = 0.15d;
    private final long maxTokens;

    public ContextAssembler(@Value("${looptrip.context.max-tokens:6000}") long maxTokens) {
        if (maxTokens < 1) throw new IllegalArgumentException("looptrip.context.max-tokens 必须大于 0");
        this.maxTokens = maxTokens;
    }

    public PromptContext assemble(PlanGenerationInput input, UserProfile suppliedProfile) {
        UserProfile profile = suppliedProfile == null ? UserProfile.empty() : suppliedProfile;
        long usableBudget = (long) Math.floor(maxTokens * (1d - SAFETY_RESERVE));
        String constraints = hardConstraints(input);
        String history = fullHistory(input.previousPlan());
        String profileSection = profile.isEmpty() ? "" : profile(profile);
        String task = taskConfirmation(input);
        List<DroppedContextSection> dropped = new ArrayList<>();

        if (profile.isEmpty()) {
            dropped.add(new DroppedContextSection("USER_PROFILE", "本节生产流程未提供用户画像"));
        }

        String user = join(constraints, history, profileSection, task);
        if (estimate(FIXED_INSTRUCTION, user) > usableBudget && !profileSection.isBlank()) {
            profileSection = "";
            dropped.add(new DroppedContextSection("USER_PROFILE", "超过可用上下文预算，按优先级先丢弃画像"));
            user = join(constraints, history, profileSection, task);
        }
        if (estimate(FIXED_INSTRUCTION, user) > usableBudget && input.previousPlan() != null) {
            history = minimalHistory(input.previousPlan());
            dropped.add(new DroppedContextSection("PREVIOUS_PLAN_SUMMARY_DETAILS",
                    "超过可用上下文预算，上一版摘要降级为目的地和天数"));
            user = join(constraints, history, profileSection, task);
        }

        List<String> included = new ArrayList<>(List.of(
                "FIXED_INSTRUCTION", "HARD_CONSTRAINTS", "PREVIOUS_PLAN_SUMMARY"));
        if (!profileSection.isBlank()) included.add("USER_PROFILE");
        included.add("TASK_CONFIRMATION");
        return new PromptContext(FIXED_INSTRUCTION, user, included, dropped,
                estimate(FIXED_INSTRUCTION, user), usableBudget);
    }

    private String hardConstraints(PlanGenerationInput input) {
        PlanRequest request = input.originalRequest();
        String feedback = input.previousProblems().isEmpty()
                ? "无（上一版已通过基础契约与 HARD 检查）"
                : input.previousProblems().stream().map(problem -> "- " + problem)
                        .collect(java.util.stream.Collectors.joining("\n"));
        String constraints = """
                ### SECTION:CONSTRAINT
                【本次硬约束】
                出发地：%s
                目的地：%s
                开始日期：%s
                天数：%d
                预算：%s 元
                偏好：%s
                酒店每晚限价：%s
                必去景点：%s
                TripPlan 的出发地、目的地、开始日期和天数必须与上述请求完全一致。
                必须按请求分别调用航班、酒店、景点和逐日天气工具；工具事实纪律不可违反。

                【上一轮全部验收反馈】
                %s
                """.formatted(request.origin(), request.destination(), request.startDate(), request.days(),
                request.budget(), blankAsNone(request.preferences()),
                request.maxNightlyPrice().signum() == 0 ? "不限价" : request.maxNightlyPrice() + " 元",
                request.mustVisit().isEmpty() ? "无" : String.join("、", request.mustVisit()), feedback);
        return constraints + factSnapshot(input.planningFacts());
    }

    private String factSnapshot(PlanningFacts facts) {
        if (facts == null || !facts.present()) {
            return """
                    
                    旅行事实快照：未提供。按需调用兼容旅行工具，所有价格和时间必须来自工具。
                    """;
        }
        return """

                【宿主已查询的旅行事实快照】
                航班：%s
                酒店：%s
                景点：%s
                天气：%s
                增强数据警告：%s
                直接使用以上快照，不要再次调用航班、酒店、景点或天气工具。
                """.formatted(facts.flights(), facts.hotels(), facts.attractions(), facts.weather(),
                facts.warnings().isEmpty() ? "无" : String.join("；", facts.warnings()));
    }
    private String fullHistory(TripPlan plan) {
        if (plan == null) return """
                ### SECTION:HISTORY
                【上一版摘要】
                无上一版行程。
                """;
        LinkedHashSet<String> hotels = new LinkedHashSet<>();
        LinkedHashSet<String> attractions = new LinkedHashSet<>();
        for (DailyPlan day : plan.dailyPlans()) {
            if (day.hotel() != null && hasText(day.hotel().name())) hotels.add(day.hotel().name());
            for (PlanActivity activity : day.activities()) {
                if (activity != null && "ATTRACTION".equals(activity.type()) && hasText(activity.name()))
                    attractions.add(activity.name());
            }
        }
        return """
                ### SECTION:HISTORY
                【上一版结构化摘要】
                目的地：%s
                天数：%d
                去程航班号：%s
                返程航班号：%s
                酒店：%s
                景点：%s
                """.formatted(textOrNone(plan.destination()), plan.days(),
                flightNumber(plan.flights() == null ? null : plan.flights().outbound()),
                flightNumber(plan.flights() == null ? null : plan.flights().returnFlight()),
                hotels.isEmpty() ? "无" : String.join("、", hotels),
                attractions.isEmpty() ? "无" : String.join("、", attractions));
    }

    private String minimalHistory(TripPlan plan) {
        return """
                ### SECTION:HISTORY
                【上一版最小摘要】
                目的地：%s
                天数：%d
                """.formatted(textOrNone(plan.destination()), plan.days());
    }

    private String profile(UserProfile profile) {
        String values = profile.preferences().stream()
                .map(preference -> "- " + preference.name() + "：" + preference.value())
                .collect(java.util.stream.Collectors.joining("\n"));
        return """
                ### SECTION:PROFILE
                【用户画像】
                %s
                """.formatted(values);
    }

    private String taskConfirmation(PlanGenerationInput input) {
        String request = input.revision()
                ? "保留已合格部分，逐项修复上述全部验收反馈，并返回完整修订版，不要只返回差异或补丁。"
                : "根据上述硬约束返回一份完整 TripPlan。";
        return """
                ### SECTION:INSTRUCTION
                【本轮任务确认】
                %s
                """.formatted(request);
    }

    private String join(String... sections) {
        return java.util.Arrays.stream(sections).filter(section -> section != null && !section.isBlank())
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private long estimate(String system, String user) {
        return java.math.BigDecimal.valueOf((long) system.length() + user.length())
                .divide(java.math.BigDecimal.valueOf(1.5d), 0, RoundingMode.CEILING).longValue();
    }

    private String flightNumber(TripFlight flight) {
        return flight == null ? "无" : textOrNone(flight.flightNumber());
    }

    private String textOrNone(String value) {
        return hasText(value) ? value.strip() : "无";
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String blankAsNone(String value) {
        return value == null || value.isBlank() ? "无特别偏好" : value.strip();
    }
}
