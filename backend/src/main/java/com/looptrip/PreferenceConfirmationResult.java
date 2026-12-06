package com.looptrip;

public record PreferenceConfirmationResult(boolean accepted, String message,
                                           PreferenceCandidate candidate,
                                           ConfirmedPreference preference) { }
