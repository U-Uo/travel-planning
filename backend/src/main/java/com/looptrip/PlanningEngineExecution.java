package com.looptrip;

record PlanningEngineExecution(boolean awaitingUser, PlanningResult result,
                               String currentNode, PlanningGraphCheckpointState checkpointState) {
}
