package com.looptrip.graph;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Predicate;

public record JoinSpec<S extends GraphState>(
        List<String> sources,
        String target,
        Duration nodeTimeout,
        Duration groupTimeout,
        Predicate<S> cancellationRequested) {

    public JoinSpec {
        sources = List.copyOf(new LinkedHashSet<>(sources));
        if (sources.isEmpty()) throw new IllegalArgumentException("Join sources must not be empty");
        if (target == null || target.isBlank()) throw new IllegalArgumentException("Join target must not be blank");
        if (nodeTimeout == null || nodeTimeout.isZero() || nodeTimeout.isNegative()) {
            throw new IllegalArgumentException("Join nodeTimeout must be positive");
        }
        if (groupTimeout == null || groupTimeout.isZero() || groupTimeout.isNegative()) {
            throw new IllegalArgumentException("Join groupTimeout must be positive");
        }
        cancellationRequested = cancellationRequested == null ? ignored -> false : cancellationRequested;
    }
}
