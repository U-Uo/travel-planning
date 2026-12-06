package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;

import com.looptrip.graph.GraphDefinition;
import com.looptrip.graph.LightGraph;
import com.looptrip.graph.NodeSpec;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class RuntimeGraphExporterTests {
    @Test
    void exportsTheExecutableEightNodeSixteenEdgeDefinitionWithoutACopy() {
        GraphDefinition<PlanningGraphState, PlanningStateDelta> definition = definition();

        RuntimeGraphView view = new RuntimeGraphExporter().export(definition);

        assertThat(view.startNode()).isEqualTo(TravelGraphFactory.PREFLIGHT);
        assertThat(view.nodes()).extracting(RuntimeGraphNode::id).containsExactlyElementsOf(nodeIds());
        assertThat(view.edges()).hasSize(16);
        assertThat(view.edges()).extracting(edge -> edge.from() + "->" + edge.to())
                .containsExactlyElementsOf(definition.edges().stream()
                        .map(edge -> edge.from() + "->" + edge.to()).toList());
        assertThat(view.joins()).singleElement().satisfies(join -> {
            assertThat(join.sources()).containsExactly("flights", "hotels", "attractions", "weather");
            assertThat(join.target()).isEqualTo("generate");
        });
        assertThat(view.terminalNodes()).containsExactly(LightGraph.END);
        assertThat(view.interruptNode()).isEqualTo("awaitUser");
        assertThat(view.maxSteps()).isEqualTo(25);
    }

    @Test
    void graphEndpointSerializesTheRuntimeDefinition() throws Exception {
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        when(engine.graphDefinition()).thenReturn(definition());

        MockMvcBuilders.standaloneSetup(new GraphController(engine, new RuntimeGraphExporter())).build()
                .perform(get("/api/graph"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startNode").value("preflight"))
                .andExpect(jsonPath("$.nodes.length()").value(8))
                .andExpect(jsonPath("$.edges.length()").value(16))
                .andExpect(jsonPath("$.joins[0].sources.length()").value(4))
                .andExpect(jsonPath("$.interruptNode").value("awaitUser"));
    }

    private GraphDefinition<PlanningGraphState, PlanningStateDelta> definition() {
        List<NodeSpec<PlanningGraphState, PlanningStateDelta>> nodes = nodeIds().stream()
                .map(id -> new NodeSpec<PlanningGraphState, PlanningStateDelta>(id, state -> null))
                .toList();
        return new TravelGraphFactory().create(nodes, Duration.ofSeconds(5), Duration.ofSeconds(10),
                state -> false, 25);
    }

    private List<String> nodeIds() {
        return List.of("preflight", "flights", "hotels", "attractions", "weather",
                "generate", "validate", "awaitUser");
    }
}
