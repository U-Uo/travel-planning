package com.looptrip;

final class PlanningEventContext {

    private static final ThreadLocal<Binding> CURRENT = new ThreadLocal<>();

    private PlanningEventContext() {
    }

    static Scope bind(int round, EventSink sink) {
        Binding previous = CURRENT.get();
        CURRENT.set(new Binding(round, sink));
        return () -> {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        };
    }

    static void emit(PlanningEventType type, String message) {
        Binding binding = CURRENT.get();
        if (binding != null) {
            SafeEventSink.emit(binding.sink(), new PlanningEvent(binding.round(), type, message));
        }
    }

    private record Binding(int round, EventSink sink) {
    }

    @FunctionalInterface
    interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
