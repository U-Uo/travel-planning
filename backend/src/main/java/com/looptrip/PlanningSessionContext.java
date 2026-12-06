package com.looptrip;

final class PlanningSessionContext {
    private static final ThreadLocal<Binding> CURRENT = new ThreadLocal<>();

    private PlanningSessionContext() { }

    static Scope bind(String sessionId, java.util.function.BooleanSupplier cancellationRequested) {
        return bind(sessionId, "course-demo-user", cancellationRequested);
    }

    static Scope bind(String sessionId, String userId,
                      java.util.function.BooleanSupplier cancellationRequested) {
        Binding previous = CURRENT.get();
        CURRENT.set(new Binding(sessionId, UserProfileFileRepository.normalizeUserId(userId), cancellationRequested));
        return () -> {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        };
    }

    static String currentSessionId() { return CURRENT.get() == null ? null : CURRENT.get().sessionId(); }
    static String currentUserId() { return CURRENT.get() == null ? "course-demo-user" : CURRENT.get().userId(); }
    static boolean isCancellationRequested() {
        Binding binding = CURRENT.get();
        return binding != null && binding.cancellationRequested().getAsBoolean();
    }

    private record Binding(String sessionId, String userId,
                           java.util.function.BooleanSupplier cancellationRequested) { }

    @FunctionalInterface
    interface Scope extends AutoCloseable {
        @Override void close();
    }
}
