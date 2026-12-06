package com.looptrip.graph;

import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

public record NodeSpec<S extends GraphState, D extends StateDelta>(
        String id,
        Function<S, D> action,
        BiFunction<S, NodeFailure, D> failureHandler) {
    public NodeSpec {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Node id must not be blank");
        Objects.requireNonNull(action, "Node action must not be null");
    }

    public NodeSpec(String id, Function<S, D> action) {
        this(id, action, null);
    }

    public D execute(S state) {
        return action.apply(state);
    }

    public D recover(S state, NodeFailure failure) {
        if (failureHandler == null) {
            if (failure.cause() instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("Node failed: " + id, failure.cause());
        }
        return failureHandler.apply(state, failure);
    }
}
