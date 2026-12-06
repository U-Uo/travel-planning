package com.looptrip;

import java.util.List;

public interface PlanningIntentRecognizer {
    PlanningIntent recognize(String utterance);

    default PlanningIntent recognize(String utterance, List<PlanningConversationTurn> conversationHistory) {
        return recognize(utterance);
    }
}
