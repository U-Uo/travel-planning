package com.looptrip;

import java.util.List;

import com.looptrip.graph.GraphDefinition;
import com.looptrip.graph.LightGraph;
import org.springframework.stereotype.Component;

@Component
final class RuntimeGraphExporter {
    RuntimeGraphView export(GraphDefinition<PlanningGraphState, PlanningStateDelta> definition) {
        List<String> terminals = definition.edges().stream()
                .map(edge -> edge.to()).filter(LightGraph.END::equals).distinct().toList();
        return new RuntimeGraphView(definition.startNode(), terminals,
                definition.nodes().stream().map(node -> new RuntimeGraphNode(node.id())).toList(),
                definition.edges().stream().map(edge -> new RuntimeGraphEdge(edge.from(), edge.to())).toList(),
                definition.joins().stream().map(join -> new RuntimeGraphJoin(join.sources(), join.target(),
                        join.nodeTimeout().toMillis(), join.groupTimeout().toMillis())).toList(),
                definition.interrupt() == null ? null : definition.interrupt().nodeId(), definition.maxSteps());
    }
}
