package com.looptrip;

import java.util.List;

public record ProfileRecall(UserProfile profile, List<ConfirmedPreference> forgottenOrDecayed) {
    public ProfileRecall {
        profile = profile == null ? UserProfile.empty() : profile;
        forgottenOrDecayed = forgottenOrDecayed == null ? List.of() : List.copyOf(forgottenOrDecayed);
    }
}
