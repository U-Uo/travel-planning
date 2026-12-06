package com.looptrip.graph;

import java.util.Objects;
import java.util.function.Predicate;

public record EdgeSpec<S extends GraphState>(String from, String to, Predicate<S> condition) {
    public EdgeSpec {
        if (from == null || from.isBlank()) throw new IllegalArgumentException("Edge source must not be blank");
        if (to == null || to.isBlank()) throw new IllegalArgumentException("Edge target must not be blank");
        Objects.requireNonNull(condition, "Edge condition must not be null");
    }

    public boolean matches(S state) {
        return condition.test(state);
    }
}
