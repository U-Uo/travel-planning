package com.looptrip;

public class PlanningSessionNotFoundException extends RuntimeException {
    public PlanningSessionNotFoundException(String sessionId) {
        super("规划会话不存在：" + sessionId);
    }
}
