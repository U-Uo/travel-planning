package com.looptrip;

import java.util.List;

public record PromptContext(String systemMessage, String userMessage,
                            List<String> includedSections,
                            List<DroppedContextSection> droppedSections,
                            long estimatedTokens, long usableBudget) {
    public PromptContext {
        includedSections = List.copyOf(includedSections);
        droppedSections = List.copyOf(droppedSections);
    }
}
