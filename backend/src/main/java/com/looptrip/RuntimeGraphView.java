package com.looptrip;

import java.util.List;

public record RuntimeGraphView(String startNode, List<String> terminalNodes,
                               List<RuntimeGraphNode> nodes, List<RuntimeGraphEdge> edges,
                               List<RuntimeGraphJoin> joins, String interruptNode, int maxSteps) {
    public RuntimeGraphView {
        terminalNodes = List.copyOf(terminalNodes);
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
        joins = List.copyOf(joins);
    }
}

record RuntimeGraphNode(String id) { }
record RuntimeGraphEdge(String from, String to) { }
record RuntimeGraphJoin(List<String> sources, String target, long nodeTimeoutMs, long groupTimeoutMs) {
    RuntimeGraphJoin { sources = List.copyOf(sources); }
}
