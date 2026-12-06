package com.looptrip.graph;

public record NodeFailure(NodeFailureType type, Throwable cause) {
}
