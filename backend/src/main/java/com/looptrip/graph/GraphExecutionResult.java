package com.looptrip.graph;

public record GraphExecutionResult<S extends GraphState>(S state, String currentNode, boolean interrupted) {
}
