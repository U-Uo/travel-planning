package com.looptrip;

import java.time.Instant;

public record RevisionRecord(String id, String sessionId, String field,
                             String beforeValue, String afterValue, String direction,
                             String condition, Instant observedAt) { }
