package com.looptrip;

public interface TripPlanCheck {
    String code();
    ConstraintCheckResult check(PlanRequest request, TripPlan plan);
}
