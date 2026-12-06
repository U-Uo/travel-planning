package com.looptrip.graph;

import java.util.function.Predicate;

public record InterruptSpec<S extends GraphState>(String nodeId, Predicate<S> shouldInterrupt) {
    public InterruptSpec {
        if (nodeId == null || nodeId.isBlank()) throw new IllegalArgumentException("Interrupt node must not be blank");
        if (shouldInterrupt == null) throw new IllegalArgumentException("Interrupt predicate must not be null");
    }
}
