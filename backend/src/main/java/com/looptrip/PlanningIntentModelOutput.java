package com.looptrip;

import java.util.Map;

public record PlanningIntentModelOutput(String action, Map<String, Object> slots, String echo) { }
