package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;

import org.junit.jupiter.api.Test;

class PlanningConversationContextTests {
    @Test
    void formatterIncludesEveryPreviousTurnAndSeparatesCurrentUtterance() {
        List<PlanningConversationTurn> history = List.of(
                new PlanningConversationTurn("酒店预算是多少", false,
                        PlanningIntentAction.ASK_QUESTION,
                        PlanningIntentGateDecisionType.DIRECT_EXECUTION,
                        "询问酒店预算", "当前酒店限价是 600 元", Clock.systemUTC().instant()),
                new PlanningConversationTurn("那调低一点", false,
                        PlanningIntentAction.REVISE_HOTEL_PRICE,
                        PlanningIntentGateDecisionType.CLARIFICATION,
                        "调低酒店限价", "希望调整到多少？", Clock.systemUTC().instant()));

        String prompt = PlanningConversationContext.withCurrentUtterance(history, "改成 500");

        assertThat(prompt).contains("用户：酒店预算是多少", "系统：当前酒店限价是 600 元",
                "用户：那调低一点", "系统：希望调整到多少？",
                "【当前用户话语（只识别或回答这一句）】\n改成 500");
    }

    @Test
    void sessionPassesStoredHistoryToRecognizerAndQuestionService() {
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        when(engine.plan(any(), any(PlanningEventSink.class))).thenReturn(result());
        CapturingRecognizer recognizer = new CapturingRecognizer();
        CapturingQuestions questions = new CapturingQuestions();
        PlanningSessionService sessions = new PlanningSessionService(engine,
                new PlanningEventSanitizer(), Runnable::run,
                mock(ScheduledExecutorService.class), Duration.ofSeconds(15), null,
                new RevisionPolicy(), new SessionProperties(), Clock.systemUTC(),
                recognizer, new PlanningIntentGate(), questions);
        String id = sessions.start(ConstraintCheckFixtures.request(
                LocalDate.parse("2026-10-01"), 3, "5000", "600"));

        sessions.chat(id, new PlanningChatRequest("第一句话", false));
        sessions.chat(id, new PlanningChatRequest("第二句话", false));

        assertThat(recognizer.lastHistory).hasSize(1);
        assertThat(recognizer.lastHistory.get(0).userText()).isEqualTo("第一句话");
        assertThat(questions.lastHistory).hasSize(1);
        assertThat(questions.lastHistory.get(0).userText()).isEqualTo("第一句话");
    }

    private static final class CapturingRecognizer implements PlanningIntentRecognizer {
        private List<PlanningConversationTurn> lastHistory = List.of();

        @Override
        public PlanningIntent recognize(String utterance) {
            return question(utterance);
        }

        @Override
        public PlanningIntent recognize(String utterance, List<PlanningConversationTurn> history) {
            lastHistory = List.copyOf(history);
            return question(utterance);
        }

        private PlanningIntent question(String utterance) {
            return new PlanningIntent(PlanningIntentAction.ASK_QUESTION,
                    new PlanningIntentSlots(null, null, List.of(), null, null, utterance, null),
                    "回答问题");
        }
    }

    private static final class CapturingQuestions implements PlanningQuestionService {
        private List<PlanningConversationTurn> lastHistory = List.of();

        @Override
        public String answer(String question, PlanRequest currentRequest) {
            return "回答";
        }

        @Override
        public String answer(String question, PlanRequest currentRequest,
                             List<PlanningConversationTurn> history) {
            lastHistory = List.copyOf(history);
            return "回答";
        }
    }

    private PlanningResult result() {
        return new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, "# v1", "model", 1,
                PlanningStatus.COMPLETED, "完成", 1, List.of(), List.of(), List.of(), List.of());
    }
}
