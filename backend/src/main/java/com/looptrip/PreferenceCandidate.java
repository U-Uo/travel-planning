package com.looptrip;

import java.time.Instant;
import java.util.List;

public record PreferenceCandidate(String id, String field, String content, String direction,
                                  String condition, PreferencePromotionState state, String reason,
                                  List<String> sourceSessionIds, Instant learnedAt, Instant updatedAt) {
    public PreferenceCandidate {
        sourceSessionIds = sourceSessionIds == null ? List.of() : List.copyOf(sourceSessionIds);
    }
}
