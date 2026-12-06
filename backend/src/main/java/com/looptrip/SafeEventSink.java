package com.looptrip;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class SafeEventSink {

    private static final Logger log = LoggerFactory.getLogger(SafeEventSink.class);

    private SafeEventSink() {
    }

    static void emit(EventSink sink, PlanningEvent event) {
        try {
            sink.emit(event);
        } catch (RuntimeException exception) {
            log.warn("planning event dropped type={} round={} reason={}", event.type(), event.round(), exception.getMessage());
        }
    }
}
