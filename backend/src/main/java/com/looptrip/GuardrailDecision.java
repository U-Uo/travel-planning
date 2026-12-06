package com.looptrip;

public record GuardrailDecision(boolean allowed, StopReport stopReport) {
    public static GuardrailDecision allow() { return new GuardrailDecision(true, null); }
    public static GuardrailDecision stop(StopReport report) { return new GuardrailDecision(false, report); }
}
