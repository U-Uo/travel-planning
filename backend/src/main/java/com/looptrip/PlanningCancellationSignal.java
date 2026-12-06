package com.looptrip;

public interface PlanningCancellationSignal {
    boolean isCancellationRequested(PlanRequest request, int nextRound);
}
