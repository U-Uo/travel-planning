package com.looptrip;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

final class Chapter6ReplayClock extends Clock {
    private Instant current = Instant.parse("2026-10-01T00:00:00Z");
    void advance(long millis) { current = current.plus(Duration.ofMillis(millis)); }
    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public Instant instant() { return current; }
}
