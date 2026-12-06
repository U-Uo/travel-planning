package com.looptrip;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class CollectingEventSink implements EventSink {

    private final List<PlanningEvent> events = new CopyOnWriteArrayList<>();

    @Override
    public void emit(PlanningEvent event) {
        events.add(event);
    }

    List<PlanningEvent> snapshot() {
        return List.copyOf(events);
    }

    List<PlanningEvent> forRound(int round) {
        return events.stream().filter(event -> event.round() == round).toList();
    }
}
