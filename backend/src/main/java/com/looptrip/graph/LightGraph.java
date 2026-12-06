package com.looptrip.graph;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Small graph executor. Nodes always read an immutable state and return a delta.
 * Fan-out deltas are kept local and merged by the coordinator after their join.
 */
public final class LightGraph {
    public static final String END = "__END__";
    private static final long CANCELLATION_POLL_MILLIS = 50;

    public <S extends GraphState, D extends StateDelta> S execute(GraphDefinition<S, D> definition, S initialState) {
        return execute(definition, initialState, ForkJoinPool.commonPool());
    }

    public <S extends GraphState, D extends StateDelta> S execute(
            GraphDefinition<S, D> definition, S initialState, ExecutorService parallelExecutor) {
        GraphExecutionResult<S> result = executeUntilInterrupt(
                definition, initialState, definition.startNode(), parallelExecutor);
        return result.state();
    }

    public <S extends GraphState, D extends StateDelta> GraphExecutionResult<S> executeUntilInterrupt(
            GraphDefinition<S, D> definition, S initialState, ExecutorService parallelExecutor) {
        return executeUntilInterrupt(definition, initialState, definition.startNode(), parallelExecutor);
    }

    public <S extends GraphState, D extends StateDelta> GraphExecutionResult<S> resume(
            GraphDefinition<S, D> definition, S restoredState, String currentNode,
            ExecutorService parallelExecutor) {
        return executeUntilInterrupt(definition, restoredState, currentNode, parallelExecutor);
    }

    private <S extends GraphState, D extends StateDelta> GraphExecutionResult<S> executeUntilInterrupt(
            GraphDefinition<S, D> definition, S initialState, String startNode,
            ExecutorService parallelExecutor) {
        Map<String, NodeSpec<S, D>> nodes = definition.nodes().stream()
                .collect(Collectors.toMap(NodeSpec::id, Function.identity()));
        S state = initialState;
        String currentNode = startNode;
        int steps = 0;

        while (true) {
            steps++;
            ensureStepBudget(definition, steps);
            String executedNode = currentNode;
            NodeSpec<S, D> node = nodes.get(executedNode);
            D delta;
            try {
                delta = requireDelta(executedNode, node.execute(state));
            } catch (RuntimeException failure) {
                delta = requireDelta(executedNode,
                        node.recover(state, new NodeFailure(NodeFailureType.ERROR, failure)));
            }
            state = requireState(executedNode, definition.reducer().apply(state, delta));

            if (definition.interrupt() != null
                    && definition.interrupt().nodeId().equals(executedNode)
                    && definition.interrupt().shouldInterrupt().test(state)) {
                return new GraphExecutionResult<>(state, executedNode, true);
            }

            List<EdgeSpec<S>> matches = matchingEdges(definition, executedNode, state);
            if (matches.isEmpty()) throw noEdge(executedNode, steps);
            if (matches.size() == 1) {
                String target = matches.get(0).to();
                if (END.equals(target)) return new GraphExecutionResult<>(state, END, false);
                currentNode = target;
                continue;
            }

            JoinSpec<S> join = matchingJoin(definition, matches);
            steps += join.sources().size();
            ensureStepBudget(definition, steps);
            state = executeJoin(definition, nodes, join, state, parallelExecutor);
            currentNode = join.target();
        }
    }

    private <S extends GraphState, D extends StateDelta> S executeJoin(
            GraphDefinition<S, D> definition,
            Map<String, NodeSpec<S, D>> nodes,
            JoinSpec<S> join,
            S sharedState,
            ExecutorService executor) {
        long startedAt = System.nanoTime();
        long nodeDeadline = startedAt + join.nodeTimeout().toNanos();
        long groupDeadline = startedAt + join.groupTimeout().toNanos();
        Map<String, Future<TimedDelta<D>>> futures = new LinkedHashMap<>();
        Map<String, D> earlyFailures = new LinkedHashMap<>();
        for (String source : join.sources()) {
            NodeSpec<S, D> node = nodes.get(source);
            try {
                futures.put(source, executor.submit(() -> {
                    D delta = node.execute(sharedState);
                    return new TimedDelta<>(System.nanoTime(), requireDelta(source, delta));
                }));
            } catch (RuntimeException failure) {
                earlyFailures.put(source, requireDelta(source,
                        node.recover(sharedState, new NodeFailure(NodeFailureType.ERROR, failure))));
            }
        }

        Map<String, D> accepted = new LinkedHashMap<>();
        boolean cancelled = false;
        for (String source : join.sources()) {
            NodeSpec<S, D> node = nodes.get(source);
            Future<TimedDelta<D>> future = futures.get(source);
            if (earlyFailures.containsKey(source)) {
                accepted.put(source, earlyFailures.get(source));
                continue;
            }
            if (cancelled || join.cancellationRequested().test(sharedState)) {
                cancelled = true;
                future.cancel(true);
                accepted.put(source, requireDelta(source,
                        node.recover(sharedState, new NodeFailure(NodeFailureType.CANCELLED, null))));
                continue;
            }
            try {
                TimedDelta<D> completed = await(future, join, sharedState, nodeDeadline, groupDeadline);
                if (completed.finishedAtNanos() > nodeDeadline || completed.finishedAtNanos() > groupDeadline) {
                    future.cancel(true);
                    accepted.put(source, requireDelta(source,
                            node.recover(sharedState, new NodeFailure(NodeFailureType.TIMED_OUT, null))));
                } else {
                    accepted.put(source, completed.delta());
                }
            } catch (JoinCancelled exception) {
                cancelled = true;
                future.cancel(true);
                accepted.put(source, requireDelta(source,
                        node.recover(sharedState, new NodeFailure(NodeFailureType.CANCELLED, null))));
            } catch (TimeoutException exception) {
                future.cancel(true);
                accepted.put(source, requireDelta(source,
                        node.recover(sharedState, new NodeFailure(NodeFailureType.TIMED_OUT, exception))));
            } catch (ExecutionException exception) {
                Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                accepted.put(source, requireDelta(source,
                        node.recover(sharedState, new NodeFailure(NodeFailureType.ERROR, cause))));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                cancelled = true;
                future.cancel(true);
                accepted.put(source, requireDelta(source,
                        node.recover(sharedState, new NodeFailure(NodeFailureType.CANCELLED, exception))));
            }
        }
        if (cancelled) {
            futures.values().forEach(future -> future.cancel(true));
            accepted.clear();
            for (String source : join.sources()) {
                NodeSpec<S, D> node = nodes.get(source);
                accepted.put(source, requireDelta(source,
                        node.recover(sharedState, new NodeFailure(NodeFailureType.CANCELLED, null))));
            }
        }

        S merged = sharedState;
        for (String source : join.sources()) {
            merged = requireState(source, definition.reducer().apply(merged, accepted.get(source)));
        }
        for (String source : join.sources()) {
            List<EdgeSpec<S>> edges = matchingEdges(definition, source, merged);
            if (edges.size() != 1 || !edges.get(0).to().equals(join.target())) {
                throw new IllegalStateException("Join source '" + source + "' did not route exactly once to '"
                        + join.target() + "'");
            }
        }
        return merged;
    }

    private <S extends GraphState, D extends StateDelta> TimedDelta<D> await(
            Future<TimedDelta<D>> future,
            JoinSpec<S> join,
            S sharedState,
            long nodeDeadline,
            long groupDeadline) throws InterruptedException, ExecutionException, TimeoutException, JoinCancelled {
        long deadline = Math.min(nodeDeadline, groupDeadline);
        while (true) {
            if (join.cancellationRequested().test(sharedState)) throw new JoinCancelled();
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                if (future.isDone()) return future.get();
                throw new TimeoutException("Join deadline exceeded");
            }
            long waitNanos = Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(CANCELLATION_POLL_MILLIS));
            try {
                return future.get(waitNanos, TimeUnit.NANOSECONDS);
            } catch (TimeoutException ignored) {
                if (System.nanoTime() >= deadline) throw ignored;
            }
        }
    }

    private <S extends GraphState, D extends StateDelta> JoinSpec<S> matchingJoin(
            GraphDefinition<S, D> definition, List<EdgeSpec<S>> matches) {
        List<String> targets = matches.stream().map(EdgeSpec::to).toList();
        return definition.joins().stream()
                .filter(join -> join.sources().size() == targets.size()
                        && join.sources().containsAll(targets)
                        && targets.containsAll(join.sources()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Multiple edges matched without a JoinSpec: " + targets));
    }

    private <S extends GraphState, D extends StateDelta> List<EdgeSpec<S>> matchingEdges(
            GraphDefinition<S, D> definition, String source, S state) {
        return definition.edges().stream()
                .filter(edge -> edge.from().equals(source) && edge.matches(state))
                .toList();
    }

    private <S extends GraphState, D extends StateDelta> void ensureStepBudget(
            GraphDefinition<S, D> definition, int steps) {
        if (steps > definition.maxSteps()) {
            throw new IllegalStateException("Graph exceeded maxSteps=" + definition.maxSteps());
        }
    }

    private IllegalStateException noEdge(String node, int step) {
        return new IllegalStateException("No edge matched non-terminal node '" + node
                + "' after graph step " + step);
    }

    private <D extends StateDelta> D requireDelta(String node, D delta) {
        if (delta == null) throw new IllegalStateException("Node returned null delta: " + node);
        return delta;
    }

    private <S extends GraphState> S requireState(String node, S state) {
        if (state == null) throw new IllegalStateException("Reducer returned null state after node: " + node);
        return state;
    }

    private record TimedDelta<D extends StateDelta>(long finishedAtNanos, D delta) {
    }

    private static final class JoinCancelled extends Exception {
    }
}
