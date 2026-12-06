package com.looptrip;

import java.util.List;

public record UserPreferenceData(String userId, boolean learningEnabled,
                                 List<RevisionRecord> revisions,
                                 List<PreferenceCandidate> candidates,
                                 List<ConfirmedPreference> confirmedPreferences,
                                 List<PreferenceAuditEntry> auditLog) {
    public UserPreferenceData {
        revisions = revisions == null ? List.of() : List.copyOf(revisions);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        confirmedPreferences = confirmedPreferences == null ? List.of() : List.copyOf(confirmedPreferences);
        auditLog = auditLog == null ? List.of() : List.copyOf(auditLog);
    }

    public static UserPreferenceData empty(String userId, boolean enabled) {
        return new UserPreferenceData(userId, enabled, List.of(), List.of(), List.of(), List.of());
    }
}
