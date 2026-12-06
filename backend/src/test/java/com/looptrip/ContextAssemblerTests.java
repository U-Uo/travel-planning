package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class ContextAssemblerTests {

    @Test
    void assemblesOrderedSectionsSummaryProfileAndAllFeedback() {
        ContextAssembler assembler = new ContextAssembler(6000);
        PlanGenerationInput input = new PlanGenerationInput(request(), 2,
                currentPlan(),
                List.of("缺少第 3 天", "C1：总预算超出 320 元"));

        PromptContext context = assembler.assemble(input,
                new UserProfile(List.of(new Preference("住宿", "安静"))));

        assertThat(context.systemMessage()).startsWith("### SECTION:INSTRUCTION")
                .contains("只能来自工具返回");
        assertThat(context.userMessage())
                .contains("### SECTION:CONSTRAINT", "缺少第 3 天", "C1：总预算超出 320 元")
                .contains("### SECTION:HISTORY", "【上一版结构化摘要】", "目的地：杭州", "天数：3")
                .contains("CA1702", "CA1703", "西湖湖滨课程酒店", "西湖风景名胜区")
                .contains("### SECTION:PROFILE", "住宿：安静")
                .contains("【本轮任务确认】", "完整修订版")
                .doesNotContain("dailyPlans", "startTime", "endTime");
        assertThat(context.userMessage().indexOf("### SECTION:CONSTRAINT"))
                .isLessThan(context.userMessage().indexOf("### SECTION:HISTORY"));
        assertThat(context.userMessage().indexOf("### SECTION:HISTORY"))
                .isLessThan(context.userMessage().indexOf("### SECTION:PROFILE"));
        assertThat(context.userMessage().lastIndexOf("### SECTION:INSTRUCTION"))
                .isGreaterThan(context.userMessage().indexOf("### SECTION:PROFILE"));
        assertThat(context.includedSections()).containsExactly("FIXED_INSTRUCTION", "HARD_CONSTRAINTS",
                "PREVIOUS_PLAN_SUMMARY", "USER_PROFILE", "TASK_CONFIRMATION");
        assertThat(context.estimatedTokens()).isLessThanOrEqualTo(context.usableBudget());
        assertThat(context.usableBudget()).isEqualTo(5100);
    }

    @Test
    void emptyProfileIsReportedAsDroppedWithoutLosingRequiredSections() {
        PromptContext context = new ContextAssembler(6000).assemble(
                new PlanGenerationInput(request(), 1, null, List.of()), UserProfile.empty());

        assertThat(context.includedSections()).contains("FIXED_INSTRUCTION", "HARD_CONSTRAINTS",
                "PREVIOUS_PLAN_SUMMARY", "TASK_CONFIRMATION").doesNotContain("USER_PROFILE");
        assertThat(context.droppedSections()).containsExactly(
                new DroppedContextSection("USER_PROFILE", "本节生产流程未提供用户画像"));
        assertThat(context.userMessage()).contains("### SECTION:CONSTRAINT", "### SECTION:HISTORY",
                "### SECTION:INSTRUCTION").doesNotContain("### SECTION:PROFILE");
    }

    @Test
    void tightBudgetDropsProfileThenReducesPreviousPlanToMinimum() {
        String huge = "超长内容".repeat(700);
        TripPlan source = Chapter4ScriptedPlanningPolicy.COMPLETE;
        TripPlan largePlan = new TripPlan(source.origin(), source.destination(), source.startDate(), source.days(),
                source.flights(), List.of(new DailyPlan(source.startDate(),
                new HotelStay(huge, "湖滨", BigDecimal.valueOf(500)),
                List.of(new PlanActivity(huge, "ATTRACTION", LocalTime.of(9, 0),
                        LocalTime.of(10, 0), "西湖区", BigDecimal.ZERO)))));
        UserProfile profile = new UserProfile(List.of(new Preference("详细偏好", huge)));

        PromptContext context = new ContextAssembler(1500).assemble(
                new PlanGenerationInput(request(), 1, largePlan, List.of("必须保留的返工要求")), profile);

        assertThat(context.userMessage()).contains("【上一版最小摘要】", "目的地：杭州", "天数：3",
                "必须保留的返工要求").doesNotContain(huge, "### SECTION:PROFILE");
        assertThat(context.droppedSections()).extracting(DroppedContextSection::section)
                .containsExactly("USER_PROFILE", "PREVIOUS_PLAN_SUMMARY_DETAILS");
        assertThat(context.includedSections()).contains("FIXED_INSTRUCTION", "HARD_CONSTRAINTS",
                "PREVIOUS_PLAN_SUMMARY", "TASK_CONFIRMATION");
    }

    @Test
    void hostFactSnapshotIsPlacedInConstraintsAndForbidsDuplicateQueries() {
        PromptContext context = new ContextAssembler(6000).assemble(
                new PlanGenerationInput(request(), 1, null, List.of(), PlanningFacts.compatibility()),
                UserProfile.empty());

        assertThat(context.userMessage()).contains("宿主已查询的旅行事实快照", "不要再次调用航班、酒店、景点或天气工具");
        assertThat(context.userMessage().indexOf("宿主已查询的旅行事实快照"))
                .isLessThan(context.userMessage().indexOf("### SECTION:HISTORY"));
    }

    private PlanRequest request() {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化景点", new BigDecimal("600"), 3,
                List.of("灵隐寺"));
    }

    private TripPlan currentPlan() {
        TripPlan source = Chapter4ScriptedPlanningPolicy.COMPLETE;
        List<DailyPlan> days = source.dailyPlans().stream().map(day -> new DailyPlan(day.date(), day.hotel(),
                day.activities().stream().map(activity -> new PlanActivity(activity.name(), "ATTRACTION",
                        activity.startTime(), activity.endTime(), activity.area(), activity.price())).toList()))
                .toList();
        return new TripPlan(source.origin(), source.destination(), source.startDate(), source.days(),
                source.flights(), days);
    }
}
