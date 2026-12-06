package com.looptrip;

import java.util.List;

public record PreferenceLearningResult(List<PreferenceCandidate> candidates,
                                       List<ConfirmedPreference> forgotten) {
    public PreferenceLearningResult {
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        forgotten = forgotten == null ? List.of() : List.copyOf(forgotten);
    }
}
