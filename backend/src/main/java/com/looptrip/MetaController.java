package com.looptrip;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MetaController {

    private final int chapter;
    private final String model;

    public MetaController(@Value("${looptrip.chapter}") int chapter,
                          @Value("${spring.ai.openai.chat.options.model}") String model) {
        this.chapter = chapter;
        this.model = model;
    }

    @GetMapping("/api/meta")
    public Map<String, Object> meta() {
        return Map.of(
                "chapter", chapter,
                "model", model,
                "capabilities", List.of("meta", "direct-llm-call", "travel-fact-tools", "feedback-loop",
                        "c1-c7-validation", "preflight", "loop-guardrails", "technical-retry"),
                "notDoneYet", List.of("database", "sse", "circuit-breaker"));
    }
}
