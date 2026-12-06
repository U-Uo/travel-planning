package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class PlanningEventSanitizerTests {
    @Test
    void onlyCopiesAllowlistedScalarFields() {
        PlanningEvent event = new PlanningEvent(2, PlanningEventType.REVIEW_COMPLETED, "检查完成", Map.of(
                "passed", false,
                "problemsCount", 3,
                "problems", List.of("secret problem"),
                "constraintResults", Map.of("C1", "secret"),
                "prompt", "secret prompt",
                "exception", new RuntimeException("secret stack")));

        PlanningStreamEvent safe = new PlanningEventSanitizer().sanitize(event);

        assertThat(safe.round()).isEqualTo(2);
        assertThat(safe.passed()).isFalse();
        assertThat(safe.problemsCount()).isEqualTo(3);
        assertThat(safe.model()).isNull();
        assertThat(safe.elapsedMs()).isNull();
        assertThat(safe.toString()).doesNotContain("secret");
    }

    @Test
    void internalDetailsStayOutOfFullResponseJson() throws Exception {
        PlanningEvent event = new PlanningEvent(1, PlanningEventType.GENERATION_COMPLETED, "完成",
                Map.of("model", "deepseek-flash", "prompt", "never expose"));

        String json = new ObjectMapper().writeValueAsString(event);

        assertThat(json).contains("GENERATION_COMPLETED").doesNotContain("details", "prompt", "never expose");
    }

    @Test
    void intentEventOnlyPublishesActionTypedSlotsAndEcho() {
        PlanningIntentSlots slots = new PlanningIntentSlots(
                java.math.BigDecimal.valueOf(3000), null, List.of(), null, null, null, null);
        PlanningEvent event = new PlanningEvent(0, PlanningEventType.INTENT_RECOGNIZED, "识别完成",
                Map.of("action", "REVISE_BUDGET", "slots", slots, "echo", "预算改为 3000",
                        "confidence", 0.72, "prompt", "secret"));

        PlanningStreamEvent safe = new PlanningEventSanitizer().sanitize(event);

        assertThat(safe.action()).isEqualTo("REVISE_BUDGET");
        assertThat(safe.slots()).isEqualTo(slots);
        assertThat(safe.echo()).isEqualTo("预算改为 3000");
        assertThat(safe.toString()).doesNotContain("0.72", "secret");
    }

    @Test
    void contextEventPublishesOnlyFourContextFields() {
        List<DroppedContextSection> dropped = List.of(
                new DroppedContextSection("USER_PROFILE", "超过预算"));
        PlanningEvent event = new PlanningEvent(1, PlanningEventType.CONTEXT_ASSEMBLED, "组装完成",
                Map.of("includedSections", List.of("FIXED_INSTRUCTION", "HARD_CONSTRAINTS"),
                        "droppedSections", dropped, "estimatedTokens", 900L, "usableBudget", 5100L,
                        "prompt", "secret", "apiKey", "secret-key"));

        PlanningStreamEvent safe = new PlanningEventSanitizer().sanitize(event);

        assertThat(safe.includedSections()).containsExactly("FIXED_INSTRUCTION", "HARD_CONSTRAINTS");
        assertThat(safe.droppedSections()).isEqualTo(dropped);
        assertThat(safe.estimatedTokens()).isEqualTo(900L);
        assertThat(safe.usableBudget()).isEqualTo(5100L);
        assertThat(safe.toString()).doesNotContain("secret", "apiKey", "prompt");
    }

    @Test
    void preferenceEventPublishesOnlyCandidateCardFields() {
        PlanningEvent event = new PlanningEvent(0, PlanningEventType.PREFERENCE_LEARNED, "发现偏好",
                Map.of("preferenceId", "p1", "preferenceField", "preferences",
                        "preferenceContent", "喜欢安静", "preferenceCondition", "带孩子",
                        "preferenceState", "CONDITIONAL_CONFIRM_REQUIRED", "confidence", 0.9,
                        "prompt", "secret", "apiKey", "secret-key"));

        PlanningStreamEvent safe = new PlanningEventSanitizer().sanitize(event);

        assertThat(safe.preferenceId()).isEqualTo("p1");
        assertThat(safe.preferenceCondition()).isEqualTo("带孩子");
        assertThat(safe.confidence()).isEqualTo(0.9d);
        assertThat(safe.toString()).doesNotContain("secret", "apiKey", "prompt");
    }

    @Test
    void factNodeCompletionPublishesOnlyGraphDisplayScalars() {
        PlanningEvent event = new PlanningEvent(1, PlanningEventType.TOOL_CALLED, "weather degraded",
                Map.of("nodeId", "weather", "phase", "COMPLETED", "outcome", "DEGRADED",
                        "reason", "fixed deadline exceeded", "resultCount", 0,
                        "rawToolResult", "private payload", "internalClassName", "SecretTool"));

        PlanningStreamEvent safe = new PlanningEventSanitizer().sanitize(event);

        assertThat(safe.nodeId()).isEqualTo("weather");
        assertThat(safe.phase()).isEqualTo("COMPLETED");
        assertThat(safe.outcome()).isEqualTo("DEGRADED");
        assertThat(safe.reason()).isEqualTo("fixed deadline exceeded");
        assertThat(safe.resultCount()).isZero();
        assertThat(safe.toString()).doesNotContain("private payload", "SecretTool");
    }
}
