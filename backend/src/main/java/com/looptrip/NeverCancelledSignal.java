package com.looptrip;

public class NeverCancelledSignal implements PlanningCancellationSignal {
    @Override public boolean isCancellationRequested(PlanRequest request, int nextRound) { return false; }
}
