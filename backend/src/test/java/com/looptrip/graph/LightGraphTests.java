package com.looptrip.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class LightGraphTests {

    @Test
    void mergesNodeDeltaBeforeChoosingTheNextEdge() {
        GraphDefinition<TestState, TestDelta> graph = new GraphDefinition<>("start",
                List.of(new NodeSpec<>("start", state -> new TestDelta(1, "finished"))),
                List.of(new EdgeSpec<>("start", LightGraph.END,
                        state -> state.value() == 1 && state.signal().equals("finished"))),
                TestState::merge, 3);

        TestState result = new LightGraph().execute(graph, new TestState(0, "initial"));

        assertThat(result).isEqualTo(new TestState(1, "finished"));
    }

    @Test
    void reportsNonTerminalNodeWithoutAMatchingEdge() {
        GraphDefinition<TestState, TestDelta> graph = new GraphDefinition<>("start",
                List.of(new NodeSpec<>("start", state -> new TestDelta(1, "unmatched"))),
                List.of(new EdgeSpec<>("start", LightGraph.END, state -> false)),
                TestState::merge, 3);

        assertThatThrownBy(() -> new LightGraph().execute(graph, new TestState(0, "initial")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No edge matched non-terminal node 'start'")
                .hasMessageContaining("graph step 1");
    }

    @Test
    void stopsAContinuouslyRoutableGraphAtMaxSteps() {
        GraphDefinition<TestState, TestDelta> graph = new GraphDefinition<>("loop",
                List.of(new NodeSpec<>("loop", state -> new TestDelta(1, "again"))),
                List.of(new EdgeSpec<>("loop", "loop", state -> true)),
                TestState::merge, 2);

        assertThatThrownBy(() -> new LightGraph().execute(graph, new TestState(0, "initial")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Graph exceeded maxSteps=2");
    }

    @Test
    void mergesBeforeInterruptAndResumesByExecutingTheWaitNodeAgain() {
        GraphDefinition<TestState, TestDelta> graph = new GraphDefinition<>("work",
                List.of(
                        new NodeSpec<>("work", state -> new TestDelta(1, "waiting")),
                        new NodeSpec<>("wait", state -> state.signal().equals("resume")
                                ? new TestDelta(1, "done") : new TestDelta(1, "interrupted"))),
                List.of(
                        new EdgeSpec<>("work", "wait", state -> state.signal().equals("waiting")),
                        new EdgeSpec<>("wait", LightGraph.END, state -> state.signal().equals("done"))),
                List.of(), new InterruptSpec<>("wait", state -> state.signal().equals("interrupted")),
                TestState::merge, 5);

        GraphExecutionResult<TestState> interrupted = new LightGraph().executeUntilInterrupt(
                graph, new TestState(0, "initial"), java.util.concurrent.ForkJoinPool.commonPool());
        assertThat(interrupted.interrupted()).isTrue();
        assertThat(interrupted.currentNode()).isEqualTo("wait");
        assertThat(interrupted.state()).isEqualTo(new TestState(2, "interrupted"));

        GraphExecutionResult<TestState> completed = new LightGraph().resume(graph,
                new TestState(interrupted.state().value(), "resume"), interrupted.currentNode(),
                java.util.concurrent.ForkJoinPool.commonPool());
        assertThat(completed.interrupted()).isFalse();
        assertThat(completed.state()).isEqualTo(new TestState(3, "done"));
    }

    private record TestState(int value, String signal) implements GraphState {
        TestState merge(TestDelta delta) {
            return new TestState(value + delta.increment(), delta.signal());
        }
    }

    private record TestDelta(int increment, String signal) implements StateDelta {
    }
}
