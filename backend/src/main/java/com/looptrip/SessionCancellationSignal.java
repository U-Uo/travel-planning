package com.looptrip;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

@Primary
@Component
public class SessionCancellationSignal implements PlanningCancellationSignal {
    @Override
    public boolean isCancellationRequested(PlanRequest request, int nextRound) {
        return PlanningSessionContext.isCancellationRequested();
    }
}
