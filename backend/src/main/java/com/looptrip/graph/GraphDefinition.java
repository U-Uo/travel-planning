package com.looptrip.graph;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

public record GraphDefinition<S extends GraphState, D extends StateDelta>(
        String startNode,
        List<NodeSpec<S, D>> nodes,
        List<EdgeSpec<S>> edges,
        List<JoinSpec<S>> joins,
        InterruptSpec<S> interrupt,
        BiFunction<S, D, S> reducer,
        int maxSteps) {

    public GraphDefinition {
        if (startNode == null || startNode.isBlank()) throw new IllegalArgumentException("Start node must not be blank");
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
        joins = List.copyOf(joins);
        Objects.requireNonNull(reducer, "Graph reducer must not be null");
        if (maxSteps < 1) throw new IllegalArgumentException("maxSteps must be positive");

        Map<String, NodeSpec<S, D>> byId = nodes.stream().collect(Collectors.toMap(NodeSpec::id, Function.identity(),
                (left, right) -> { throw new IllegalArgumentException("Duplicate node id: " + left.id()); }));
        if (!byId.containsKey(startNode)) throw new IllegalArgumentException("Unknown start node: " + startNode);

        HashSet<String> known = new HashSet<>(byId.keySet());
        for (EdgeSpec<S> edge : edges) {
            if (!known.contains(edge.from())) throw new IllegalArgumentException("Unknown edge source: " + edge.from());
            if (!LightGraph.END.equals(edge.to()) && !known.contains(edge.to())) {
                throw new IllegalArgumentException("Unknown edge target: " + edge.to());
            }
        }
        for (JoinSpec<S> join : joins) {
            if (!known.containsAll(join.sources())) throw new IllegalArgumentException("Unknown join source");
            if (!known.contains(join.target())) throw new IllegalArgumentException("Unknown join target: " + join.target());
        }
        if (interrupt != null && !known.contains(interrupt.nodeId())) {
            throw new IllegalArgumentException("Unknown interrupt node: " + interrupt.nodeId());
        }
    }

    public GraphDefinition(String startNode, List<NodeSpec<S, D>> nodes, List<EdgeSpec<S>> edges,
                           List<JoinSpec<S>> joins, BiFunction<S, D, S> reducer, int maxSteps) {
        this(startNode, nodes, edges, joins, null, reducer, maxSteps);
    }

    public GraphDefinition(String startNode, List<NodeSpec<S, D>> nodes, List<EdgeSpec<S>> edges,
                           BiFunction<S, D, S> reducer, int maxSteps) {
        this(startNode, nodes, edges, List.of(), null, reducer, maxSteps);
    }
}
