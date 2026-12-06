package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PlanningIntentChatControllerTests {
    @Test
    void unknownClarificationAndQuestionNeverTouchPlanningEngine() throws Exception {
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        when(engine.plan(any(), any(PlanningEventSink.class))).thenReturn(result());
        AtomicReference<PlanningIntent> next = new AtomicReference<>();
        PlanningIntentRecognizer recognizer = utterance -> next.get();
        PlanningQuestionService questions = (question, request) -> "课程快照显示 17:30 关闭";
        PlanningSessionService sessions = service(engine, recognizer, questions);
        String id = sessions.start(request());
        clearInvocations(engine);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new PlanController(sessions)).build();

        next.set(PlanningIntent.unknown("没听懂"));
        mvc.perform(post("/api/plan/{id}/chat", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"utterance\":\"随便改改\",\"confirmed\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent.action").value("UNKNOWN"))
                .andExpect(jsonPath("$.decision").value("CLARIFICATION"));
        verifyNoInteractions(engine);

        next.set(new PlanningIntent(PlanningIntentAction.REVISE_BUDGET,
                PlanningIntentSlots.empty(), "调整预算"));
        mvc.perform(post("/api/plan/{id}/chat", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"utterance\":\"太贵了\",\"confirmed\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent.action").value("REVISE_BUDGET"))
                .andExpect(jsonPath("$.decision").value("CLARIFICATION"))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("总预算")));
        verifyNoInteractions(engine);

        next.set(new PlanningIntent(PlanningIntentAction.ASK_QUESTION,
                new PlanningIntentSlots(null, null, List.of(), null, null, "雷峰塔几点关门", null),
                "询问雷峰塔开放时间"));
        mvc.perform(post("/api/plan/{id}/chat", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"utterance\":\"雷峰塔几点关门\",\"confirmed\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent.action").value("ASK_QUESTION"))
                .andExpect(jsonPath("$.decision").value("DIRECT_EXECUTION"))
                .andExpect(jsonPath("$.text").value("课程快照显示 17:30 关闭"));
        verifyNoInteractions(engine);

        PlanningSessionSnapshot snapshot = sessions.snapshot(id);
        assertThat(snapshot.events()).anyMatch(event -> event.type() == PlanningEventType.INTENT_RECOGNIZED);
        assertThat(snapshot.events()).noneMatch(event -> event.type() == PlanningEventType.ROUND_STARTED);
    }

    private PlanningSessionService service(TravelPlanningEngine engine,
                                           PlanningIntentRecognizer recognizer,
                                           PlanningQuestionService questions) {
        return new PlanningSessionService(engine, new PlanningEventSanitizer(), Runnable::run,
                mock(ScheduledExecutorService.class), Duration.ofSeconds(15), null,
                new RevisionPolicy(), new SessionProperties(), Clock.systemUTC(),
                recognizer, new PlanningIntentGate(), questions);
    }

    private PlanningResult result() {
        return new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, "# v1", "model", 1,
                PlanningStatus.COMPLETED, "完成", 1, List.of(), List.of(), List.of(), List.of());
    }

    private PlanRequest request() {
        return ConstraintCheckFixtures.request(java.time.LocalDate.parse("2026-10-01"), 3, "5000", "600");
    }
}
