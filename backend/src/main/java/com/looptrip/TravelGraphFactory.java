package com.looptrip;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

import com.looptrip.graph.EdgeSpec;
import com.looptrip.graph.GraphDefinition;
import com.looptrip.graph.InterruptSpec;
import com.looptrip.graph.JoinSpec;
import com.looptrip.graph.LightGraph;
import com.looptrip.graph.NodeSpec;
import org.springframework.stereotype.Component;

/** The single executable topology used by the engine, tests and graph export. */
@Component
final class TravelGraphFactory {
    static final String PREFLIGHT = "preflight";
    static final String FLIGHTS = "flights";
    static final String HOTELS = "hotels";
    static final String ATTRACTIONS = "attractions";
    static final String WEATHER = "weather";
    static final String GENERATE = "generate";
    static final String VALIDATE = "validate";
    static final String AWAIT_USER = "awaitUser";

    GraphDefinition<PlanningGraphState, PlanningStateDelta> create(
            List<NodeSpec<PlanningGraphState, PlanningStateDelta>> nodes,
            Duration nodeTimeout, Duration groupTimeout,
            Predicate<PlanningGraphState> cancellationRequested, int maxSteps) {
        List<EdgeSpec<PlanningGraphState>> edges = List.of(
                new EdgeSpec<>(PREFLIGHT, LightGraph.END,
                        state -> state.signal() == PlanningGraphSignal.PREFLIGHT_STOPPED),
                new EdgeSpec<>(PREFLIGHT, FLIGHTS,
                        state -> state.signal() == PlanningGraphSignal.PREFLIGHT_ALLOWED),
                new EdgeSpec<>(PREFLIGHT, HOTELS,
                        state -> state.signal() == PlanningGraphSignal.PREFLIGHT_ALLOWED),
                new EdgeSpec<>(PREFLIGHT, ATTRACTIONS,
                        state -> state.signal() == PlanningGraphSignal.PREFLIGHT_ALLOWED),
                new EdgeSpec<>(PREFLIGHT, WEATHER,
                        state -> state.signal() == PlanningGraphSignal.PREFLIGHT_ALLOWED),
                new EdgeSpec<>(FLIGHTS, GENERATE, state -> state.facts().complete()),
                new EdgeSpec<>(HOTELS, GENERATE, state -> state.facts().complete()),
                new EdgeSpec<>(ATTRACTIONS, GENERATE, state -> state.facts().complete()),
                new EdgeSpec<>(WEATHER, GENERATE, state -> state.facts().complete()),
                new EdgeSpec<>(GENERATE, LightGraph.END,
                        state -> state.signal() == PlanningGraphSignal.CANCELLED),
                new EdgeSpec<>(GENERATE, LightGraph.END,
                        state -> state.signal() == PlanningGraphSignal.GUARDED),
                new EdgeSpec<>(GENERATE, VALIDATE,
                        state -> state.signal() == PlanningGraphSignal.GENERATED),
                new EdgeSpec<>(VALIDATE, GENERATE,
                        state -> state.signal() == PlanningGraphSignal.VALIDATED && !state.acceptedCandidate()),
                new EdgeSpec<>(VALIDATE, AWAIT_USER,
                        state -> state.signal() == PlanningGraphSignal.VALIDATED && state.acceptedCandidate()),
                new EdgeSpec<>(AWAIT_USER, LightGraph.END,
                        state -> state.signal() == PlanningGraphSignal.USER_SATISFIED),
                new EdgeSpec<>(AWAIT_USER, GENERATE,
                        state -> state.signal() == PlanningGraphSignal.USER_REVISION));
        JoinSpec<PlanningGraphState> factsJoin = new JoinSpec<>(
                List.of(FLIGHTS, HOTELS, ATTRACTIONS, WEATHER), GENERATE,
                nodeTimeout, groupTimeout, cancellationRequested);
        return new GraphDefinition<>(PREFLIGHT, nodes, edges, List.of(factsJoin),
                new InterruptSpec<>(AWAIT_USER,
                        state -> state.signal() == PlanningGraphSignal.AWAITING_USER),
                PlanningGraphState::merge, maxSteps);
    }
}
