package com.looptrip;

import java.time.Instant;

public record PreferenceAuditEntry(Instant time, String action, String preferenceId, String reason) { }
