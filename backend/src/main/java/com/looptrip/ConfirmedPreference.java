package com.looptrip;

import java.time.Instant;
import java.util.List;

public record ConfirmedPreference(String id, String field, String content, String direction,
                                  double confidence, String condition, Instant learnedAt,
                                  Instant confirmedAt, Instant lastUsedAt, Instant lastDecayedAt,
                                  List<String> sourceSessionIds) {
    public ConfirmedPreference {
        sourceSessionIds = sourceSessionIds == null ? List.of() : List.copyOf(sourceSessionIds);
        condition = condition == null ? "" : condition;
    }

    ConfirmedPreference usedAt(Instant time) {
        return new ConfirmedPreference(id, field, content, direction, confidence, condition,
                learnedAt, confirmedAt, time, lastDecayedAt, sourceSessionIds);
    }

    ConfirmedPreference decayed(double nextConfidence, Instant time) {
        return new ConfirmedPreference(id, field, content, direction, nextConfidence, condition,
                learnedAt, confirmedAt, lastUsedAt, time, sourceSessionIds);
    }
}
