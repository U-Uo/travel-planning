package com.looptrip;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
public class ChatPlanningQuestionService implements PlanningQuestionService {
    private final ChatClient chatClient;

    public ChatPlanningQuestionService(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @Override
    public String answer(String question, PlanRequest currentRequest) {
        return answer(question, currentRequest, List.of());
    }

    @Override
    public String answer(String question, PlanRequest currentRequest,
                         List<PlanningConversationTurn> conversationHistory) {
        return chatClient.prompt()
                .system("你是旅行事实问答助手。简洁回答问题；不确定或课程快照未提供的事实要明确说明无法确认。")
                .user("当前行程目的地：" + currentRequest.destination() + "\n"
                        + PlanningConversationContext.withCurrentUtterance(conversationHistory, question))
                .call().content();
    }
}
