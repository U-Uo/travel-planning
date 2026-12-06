package com.looptrip;

import java.util.List;

public record UserProfile(List<Preference> preferences) {
    public UserProfile {
        preferences = preferences == null ? List.of() : preferences.stream()
                .filter(preference -> preference != null
                        && !preference.name().isBlank() && !preference.value().isBlank())
                .toList();
    }

    public static UserProfile empty() {
        return new UserProfile(List.of());
    }

    public boolean isEmpty() {
        return preferences.isEmpty();
    }
}
