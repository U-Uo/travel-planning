package com.looptrip;

public class SessionCapacityException extends RuntimeException {
    private final String reason;
    private final String suggestion;

    public SessionCapacityException(String reason, String suggestion) {
        super(reason);
        this.reason = reason;
        this.suggestion = suggestion;
    }

    public String reason() { return reason; }
    public String suggestion() { return suggestion; }
}
