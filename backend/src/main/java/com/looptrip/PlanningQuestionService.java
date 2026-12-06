package com.looptrip;

import java.util.List;

public interface PlanningQuestionService {
    String answer(String question, PlanRequest currentRequest);

    default String answer(String question, PlanRequest currentRequest,
                          List<PlanningConversationTurn> conversationHistory) {
        return answer(question, currentRequest);
    }
}
