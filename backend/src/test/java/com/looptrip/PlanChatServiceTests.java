package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class PlanChatServiceTests {
    @Test
    void systemPromptKeepsToolFactDiscipline() {
        assertThat(ContextAssembler.FIXED_INSTRUCTION)
                .contains("只能来自工具返回", "不得用模型记忆", "该城市/日期暂无数据", "不要生成总花费字段");
    }

    @Test
    void usesEntityAndTurnsParsingFailureIntoRoundProblem() {
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        ChatClient client = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec spec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec response = mock(ChatClient.CallResponseSpec.class);
        when(builder.build()).thenReturn(client);
        when(client.prompt()).thenReturn(spec);
        when(spec.system(anyString())).thenReturn(spec);
        when(spec.user(anyString())).thenReturn(spec);
        when(spec.tools(org.mockito.ArgumentMatchers.<Object[]>any())).thenReturn(spec);
        when(spec.call()).thenReturn(response);
        when(response.entity(TripPlan.class)).thenThrow(new IllegalArgumentException("invalid JSON"));

        PromptDumper dumper = mock(PromptDumper.class);
        ContextAssembler assembler = mock(ContextAssembler.class);
        PromptContext context = new PromptContext("system", "user", List.of("FIXED_INSTRUCTION"),
                List.of(new DroppedContextSection("USER_PROFILE", "未提供")), 100, 5100);
        when(assembler.assemble(any(PlanGenerationInput.class), any(UserProfile.class))).thenReturn(context);
        EventSink eventSink = mock(EventSink.class);
        PreferenceService preferences = mock(PreferenceService.class);
        UserProfile recalledProfile = new UserProfile(List.of(new Preference("preferences", "喜欢安静")));
        when(preferences.recallWithEvents(eq("course-demo-user"), any(PlanRequest.class)))
                .thenReturn(new ProfileRecall(recalledProfile, List.of()));
        PlanChatService service = new PlanChatService(builder, mock(TravelTools.class),
                "deepseek-flash", dumper, assembler, preferences);
        GeneratedPlan generated;
        try (PlanningSessionContext.Scope ignored = PlanningSessionContext.bind("session-test", () -> false)) {
            generated = service.generate(new PlanGenerationInput(request(), 1, null, List.of()), eventSink);
        }
        assertThat(generated.tripPlan()).isNull();
        assertThat(generated.generationProblems()).containsExactly("结构化结果解析失败：invalid JSON");
        ArgumentCaptor<String> dumpedUser = ArgumentCaptor.forClass(String.class);
        verify(dumper).dump(eq("session-test"), eq(1), eq("system"), dumpedUser.capture());
        verify(spec).user(dumpedUser.getValue());
        InOrder beforeModelCall = inOrder(eventSink, dumper, client);
        beforeModelCall.verify(eventSink).emit(org.mockito.ArgumentMatchers.argThat(event ->
                event.type() == PlanningEventType.CONTEXT_ASSEMBLED
                        && event.details().get("estimatedTokens").equals(100L)
                        && event.details().get("usableBudget").equals(5100L)));
        beforeModelCall.verify(dumper).dump(eq("session-test"), eq(1), eq("system"), eq("user"));
        beforeModelCall.verify(client).prompt();
        verify(spec).system("system");
        verify(response).entity(TripPlan.class);
        verify(assembler).assemble(any(PlanGenerationInput.class), eq(recalledProfile));
    }

    @Test
    void completeHostFactSnapshotPreventsDuplicateToolRegistration() {
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        ChatClient client = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec spec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec response = mock(ChatClient.CallResponseSpec.class);
        when(builder.build()).thenReturn(client);
        when(client.prompt()).thenReturn(spec);
        when(spec.system(anyString())).thenReturn(spec);
        when(spec.user(anyString())).thenReturn(spec);
        when(spec.call()).thenReturn(response);
        when(response.entity(TripPlan.class)).thenReturn(Chapter4ScriptedPlanningPolicy.COMPLETE);
        ContextAssembler assembler = mock(ContextAssembler.class);
        when(assembler.assemble(any(), any())).thenReturn(new PromptContext(
                "system", "facts", List.of("HARD_CONSTRAINTS"), List.of(), 10, 100));
        PreferenceService preferences = mock(PreferenceService.class);
        when(preferences.recallWithEvents(anyString(), any())).thenReturn(
                new ProfileRecall(UserProfile.empty(), List.of()));
        TravelTools tools = mock(TravelTools.class);
        PlanChatService service = new PlanChatService(builder, tools, "model", mock(PromptDumper.class),
                assembler, preferences);

        GeneratedPlan result = service.generate(new PlanGenerationInput(
                request(), 1, null, List.of(), PlanningFacts.compatibility()), event -> { });

        assertThat(result.tripPlan()).isNotNull();
        verify(spec, never()).tools(org.mockito.ArgumentMatchers.<Object[]>any());
        verifyNoInteractions(tools);
    }

    private PlanRequest request() {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化景点", new BigDecimal("600"), 3);
    }
}
