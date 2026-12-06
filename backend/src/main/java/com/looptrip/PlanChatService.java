package com.looptrip;

import java.util.concurrent.TimeUnit;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class PlanChatService implements PlanGenerator {
    private final ChatClient chatClient;
    private final TravelTools travelTools;
    private final String model;
    private final PromptDumper promptDumper;
    private final ContextAssembler contextAssembler;
    private final PreferenceService preferenceService;

    @org.springframework.beans.factory.annotation.Autowired
    public PlanChatService(ChatClient.Builder builder,
                           TravelTools travelTools,
                           @Value("${spring.ai.openai.chat.options.model}") String model,
                           PromptDumper promptDumper,
                           ContextAssembler contextAssembler,
                           PreferenceService preferenceService) {
        this.chatClient = builder.build();
        this.travelTools = travelTools;
        this.model = model;
        this.promptDumper = promptDumper;
        this.contextAssembler = contextAssembler;
        this.preferenceService = preferenceService;
    }

    PlanChatService(ChatClient.Builder builder, TravelTools travelTools, String model,
                    PromptDumper promptDumper, ContextAssembler contextAssembler) {
        this(builder, travelTools, model, promptDumper, contextAssembler, null);
    }

    @Override
    public GeneratedPlan generate(PlanGenerationInput input, EventSink eventSink) {
        long startedAt = System.nanoTime();
        try (PlanningEventContext.Scope ignored = PlanningEventContext.bind(input.round(), eventSink)) {
            ProfileRecall recall = preferenceService == null
                    ? new ProfileRecall(UserProfile.empty(), java.util.List.of())
                    : preferenceService.recallWithEvents(PlanningSessionContext.currentUserId(), input.originalRequest());
            for (ConfirmedPreference forgotten : recall.forgottenOrDecayed()) {
                SafeEventSink.emit(eventSink, preferenceEvent(input.round(), PlanningEventType.PREFERENCE_FORGOTTEN,
                        "偏好因长期未使用已衰减或删除", forgotten));
            }
            PromptContext context = contextAssembler.assemble(input, recall.profile());
            SafeEventSink.emit(eventSink, new PlanningEvent(input.round(), PlanningEventType.CONTEXT_ASSEMBLED,
                    "本轮模型上下文已组装",
                    java.util.Map.of("includedSections", context.includedSections(),
                            "droppedSections", context.droppedSections(),
                            "estimatedTokens", context.estimatedTokens(),
                            "usableBudget", context.usableBudget())));
            promptDumper.dump(PlanningSessionContext.currentSessionId(), input.round(),
                    context.systemMessage(), context.userMessage());
            ChatClient.ChatClientRequestSpec prompt = chatClient.prompt()
                    .system(context.systemMessage())
                    .user(context.userMessage());
            if (!input.planningFacts().present()) prompt.tools(travelTools);
            TripPlan tripPlan = prompt.call()
                    .entity(TripPlan.class);
            if (tripPlan == null) return parseFailure(startedAt, "模型未返回 TripPlan");
            return new GeneratedPlan(tripPlan, model, elapsed(startedAt), java.util.List.of());
        } catch (TransientAiException exception) {
            throw new ModelCallException("模型调用失败，请稍后重试", exception, true);
        } catch (NonTransientAiException exception) {
            throw new ModelCallException("模型调用失败，请稍后重试", exception, isRetryableTechnicalFailure(exception));
        } catch (IllegalArgumentException exception) {
            return parseFailure(startedAt, rootMessage(exception));
        } catch (Exception exception) {
            throw new ModelCallException("模型调用失败，请稍后重试", exception, isRetryableTechnicalFailure(exception));
        }
    }

    private PlanningEvent preferenceEvent(int round, PlanningEventType type, String message,
                                           ConfirmedPreference preference) {
        return new PlanningEvent(round, type, message, java.util.Map.of(
                "preferenceId", preference.id(),
                "preferenceField", preference.field(),
                "preferenceContent", preference.content(),
                "preferenceCondition", preference.condition(),
                "preferenceState", type.name(),
                "confidence", preference.confidence()));
    }

    private GeneratedPlan parseFailure(long startedAt, String detail) {
        return new GeneratedPlan(null, model, elapsed(startedAt),
                java.util.List.of("结构化结果解析失败：" + detail));
    }

    private long elapsed(long startedAt) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
    }

    private String rootMessage(Throwable exception) {
        Throwable current = exception;
        while (current.getCause() != null) current = current.getCause();
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
    }

    private boolean isRetryableTechnicalFailure(Throwable exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof java.net.SocketTimeoutException
                    || current instanceof java.net.http.HttpTimeoutException
                    || current instanceof java.util.concurrent.TimeoutException) return true;
            String message = current.getMessage();
            if (message != null && (message.matches("(?s).*\\b429\\b.*")
                    || message.matches("(?s).*\\b5\\d\\d\\b.*"))) return true;
            current = current.getCause();
        }
        return false;
    }
}
