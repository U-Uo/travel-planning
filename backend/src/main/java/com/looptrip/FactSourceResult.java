package com.looptrip;

import java.util.List;

public record FactSourceResult<T>(FactSourceStatus status, List<T> data, String reason, int attempts) {
    public FactSourceResult {
        data = data == null ? List.of() : List.copyOf(data);
        reason = reason == null ? "" : reason;
        if (attempts < 0) throw new IllegalArgumentException("attempts must not be negative");
    }

    public boolean available() {
        return status == FactSourceStatus.AVAILABLE;
    }

    static <T> FactSourceResult<T> available(List<T> data, int attempts) {
        return new FactSourceResult<>(FactSourceStatus.AVAILABLE, data, "", attempts);
    }

    static <T> FactSourceResult<T> noData(String reason, int attempts) {
        return new FactSourceResult<>(FactSourceStatus.NO_DATA, List.of(), reason, attempts);
    }

    static <T> FactSourceResult<T> failed(String reason, int attempts) {
        return new FactSourceResult<>(FactSourceStatus.FAILED, List.of(), reason, attempts);
    }

    static <T> FactSourceResult<T> timedOut(String reason) {
        return new FactSourceResult<>(FactSourceStatus.TIMED_OUT, List.of(), reason, 0);
    }

    static <T> FactSourceResult<T> cancelled(String reason) {
        return new FactSourceResult<>(FactSourceStatus.CANCELLED, List.of(), reason, 0);
    }
}
