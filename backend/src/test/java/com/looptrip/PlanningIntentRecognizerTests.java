package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class PlanningIntentRecognizerTests {
    @Test
    void rulesShortCircuitWithoutCallingModelIncludingRelativeAmounts() {
        ModelPlanningIntentRecognizer model = mock(ModelPlanningIntentRecognizer.class);
        CascadingPlanningIntentRecognizer recognizer = new CascadingPlanningIntentRecognizer(model);

        assertThat(recognizer.recognize("取消").action()).isEqualTo(PlanningIntentAction.CANCEL);
        assertThat(recognizer.recognize("停").action()).isEqualTo(PlanningIntentAction.CANCEL);
        assertThat(recognizer.recognize("回滚到 2").slots().version()).isEqualTo(2);
        assertThat(recognizer.recognize("还是上一版好").action()).isEqualTo(PlanningIntentAction.ROLLBACK);
        PlanningIntent hotel = recognizer.recognize("酒店太贵");
        assertThat(hotel.action()).isEqualTo(PlanningIntentAction.REVISE_HOTEL_PRICE);
        assertThat(hotel.slots().maxHotelPrice()).isNull();
        PlanningIntent budget = recognizer.recognize("太贵了");
        assertThat(budget.action()).isEqualTo(PlanningIntentAction.REVISE_BUDGET);
        assertThat(budget.slots().budget()).isNull();
        verifyNoInteractions(model);
    }

    @Test
    void allNineActionsAreLegalRecognizerResults() {
        ModelPlanningIntentRecognizer model = mock(ModelPlanningIntentRecognizer.class);
        CascadingPlanningIntentRecognizer recognizer = new CascadingPlanningIntentRecognizer(model);
        for (PlanningIntentAction action : PlanningIntentAction.values()) {
            String utterance = "模型场景-" + action;
            PlanningIntent expected = new PlanningIntent(action, slotsFor(action), action.name());
            when(model.recognize(utterance)).thenReturn(expected);
            assertThat(recognizer.recognize(utterance).action()).isEqualTo(action);
        }
    }

    @Test
    void modelLayerMapsPaceMustVisitNewSessionAndQuestionActions() {
        ModelPlanningIntentRecognizer model = mock(ModelPlanningIntentRecognizer.class);
        CascadingPlanningIntentRecognizer recognizer = new CascadingPlanningIntentRecognizer(model);
        List<PlanningIntentAction> actions = List.of(PlanningIntentAction.ADJUST_PACE,
                PlanningIntentAction.ADD_MUST_VISIT, PlanningIntentAction.NEW_SESSION,
                PlanningIntentAction.ASK_QUESTION);
        for (PlanningIntentAction action : actions) {
            String utterance = "model-action-" + action;
            when(model.recognize(utterance)).thenReturn(new PlanningIntent(action, slotsFor(action), action.name()));
            assertThat(recognizer.recognize(utterance).action()).isEqualTo(action);
        }
    }

    @Test
    void unknownEnumAndWrongSlotTypesBecomeUnknownWithoutThrowing() {
        assertThat(ModelPlanningIntentRecognizer.validate(
                new PlanningIntentModelOutput("DO_MAGIC", Map.of(), "magic")).action())
                .isEqualTo(PlanningIntentAction.UNKNOWN);
        assertThat(ModelPlanningIntentRecognizer.validate(
                new PlanningIntentModelOutput("REVISE_BUDGET", Map.of("budget", "三千"), "budget")).action())
                .isEqualTo(PlanningIntentAction.UNKNOWN);
    }

    @Test
    void missingRequiredSlotSurvivesRecognitionAndIsClarifiedByGate() {
        PlanningIntent intent = ModelPlanningIntentRecognizer.validate(
                new PlanningIntentModelOutput("REVISE_BUDGET", Map.of(), "调整预算"));
        assertThat(intent.action()).isEqualTo(PlanningIntentAction.REVISE_BUDGET);
        PlanningIntentGateDecision decision = new PlanningIntentGate()
                .decide(intent, ConstraintCheckFixtures.request(
                        java.time.LocalDate.parse("2026-10-01"), 3, "5000", "600"), 1, false);
        assertThat(decision.decision()).isEqualTo(PlanningIntentGateDecisionType.CLARIFICATION);
        assertThat(decision.text()).contains("总预算", "多少");
    }

    private PlanningIntentSlots slotsFor(PlanningIntentAction action) {
        return switch (action) {
            case REVISE_BUDGET -> new PlanningIntentSlots(java.math.BigDecimal.valueOf(3000), null, List.of(), null, null, null, null);
            case REVISE_HOTEL_PRICE -> new PlanningIntentSlots(null, java.math.BigDecimal.valueOf(500), List.of(), null, null, null, null);
            case ADD_MUST_VISIT -> new PlanningIntentSlots(null, null, List.of("西湖"), null, null, null, null);
            case ADJUST_PACE -> new PlanningIntentSlots(null, null, List.of(), "慢一些", null, null, null);
            case ROLLBACK -> new PlanningIntentSlots(null, null, List.of(), null, null, null, 1);
            case NEW_SESSION -> new PlanningIntentSlots(null, null, List.of(), null, "南京", null, null);
            case ASK_QUESTION -> new PlanningIntentSlots(null, null, List.of(), null, null, "几点关门", null);
            default -> PlanningIntentSlots.empty();
        };
    }
}
