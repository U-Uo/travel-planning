package com.looptrip;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@WebMvcTest(PlanController.class)
class PlanControllerTests {
    private static final String VALID_REQUEST = """
            {"origin":"北京","destination":"杭州","startDate":"2026-10-01","days":3,
             "budget":5000,"preferences":"文化景点","maxNightlyPrice":600,"maxRounds":3}
            """;
    @Autowired private MockMvc mockMvc;
    @MockitoBean private PlanningSessionService sessions;

    @Test
    void startsAsynchronousPlanningSession() throws Exception {
        when(sessions.start(any())).thenReturn("session-1");
        mockMvc.perform(post("/api/plan/ask").contentType(MediaType.APPLICATION_JSON).content(VALID_REQUEST))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.sessionId").value("session-1"));
    }

    @Test
    void bindsExplicitUserIdAndDefaultsLegacyCalls() throws Exception {
        when(sessions.start(any(PlanRequest.class), org.mockito.ArgumentMatchers.eq("alice")))
                .thenReturn("session-alice");
        mockMvc.perform(post("/api/plan/ask").header("X-User-Id", "alice")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_REQUEST))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.sessionId").value("session-alice"));
        verify(sessions).start(any(PlanRequest.class), org.mockito.ArgumentMatchers.eq("alice"));
    }

    @Test
    void confirmsLearnedPreferenceThroughSessionEndpoint() throws Exception {
        PreferenceConfirmationResult result = new PreferenceConfirmationResult(true, "偏好已记住", null,
                new ConfirmedPreference("p1", "preferences", "喜欢安静", "SET:喜欢安静", 1d, "",
                        java.time.Instant.now(), java.time.Instant.now(), java.time.Instant.now(), null,
                        List.of("s1", "s2", "s3")));
        when(sessions.confirmPreference("session-1", "candidate-1", true)).thenReturn(result);

        mockMvc.perform(post("/api/plan/session-1/preferences/candidate-1/confirmation")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remember\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.preference.content").value("喜欢安静"));
    }

    @Test
    void returnsReconnectSnapshot() throws Exception {
        when(sessions.snapshot("session-1")).thenReturn(new PlanningSessionSnapshot(
                "session-1", PlanningSessionState.RUNNING, List.of(), null, null));
        mockMvc.perform(get("/api/plan/session-1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("RUNNING"));
    }

    @Test
    void exposesSseStream() throws Exception {
        when(sessions.subscribe("session-1")).thenReturn(new SseEmitter(0L));
        mockMvc.perform(get("/api/plan/session-1/events"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
    }

    @Test
    void cancellationIsIdempotentHttpAction() throws Exception {
        when(sessions.cancel("session-1")).thenReturn(new CancelPlanningResponse(
                "session-1", true, "正在收尾当前一轮", PlanningSessionState.RUNNING, null));
        mockMvc.perform(post("/api/plan/session-1/cancel"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.message").value("正在收尾当前一轮"));
    }

    @Test
    void revisionRejectionCarriesReasonAndSuggestion() throws Exception {
        when(sessions.revise(org.mockito.ArgumentMatchers.eq("session-1"), any())).thenReturn(
                new RevisionPlanningResponse("session-1", false, "不能修改目的地", "请开新会话",
                        null, PlanningSessionState.CLOSED));
        mockMvc.perform(post("/api/plan/session-1/revisions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"上海\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(false))
                .andExpect(jsonPath("$.suggestion").value("请开新会话"));
    }

    @Test
    void missingRollbackVersionReturnsAvailableVersions() throws Exception {
        when(sessions.rollback("session-1", 9)).thenReturn(new RollbackPlanningResponse(
                "session-1", false, "指定版本不存在", "请选择可用版本列表中的版本",
                2, List.of(1, 2), null));
        mockMvc.perform(post("/api/plan/session-1/rollback").param("version", "9"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(false))
                .andExpect(jsonPath("$.availableVersions[0]").value(1));
    }

    @Test
    void resumesAwaitingSessionWithoutExposingCheckpointFields() throws Exception {
        when(sessions.resume(org.mockito.ArgumentMatchers.eq("session-1"), any())).thenReturn(
                new PlanningResumeResponse("session-1", true, false, false,
                        PlanningSessionState.REVISING, "修改已接受", "正在复用事实生成修订版",
                        Chapter4ScriptedPlanningPolicy.COMPLETE, "# allowed"));

        mockMvc.perform(post("/api/plan/session-1/resume").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"REVISE\",\"revision\":{\"budget\":6000}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.state").value("REVISING"))
                .andExpect(jsonPath("$.plan.destination").exists())
                .andExpect(jsonPath("$.schemaVersion").doesNotExist())
                .andExpect(jsonPath("$.currentNode").doesNotExist())
                .andExpect(jsonPath("$.graphState").doesNotExist());
    }
}
