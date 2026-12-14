package com.looptrip;

public class SessionAccessDeniedException extends RuntimeException {
    public SessionAccessDeniedException(String sessionId) {
        super("无权访问会话：" + sessionId);
    }
}
