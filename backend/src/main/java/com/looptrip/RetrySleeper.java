package com.looptrip;

import org.springframework.stereotype.Component;

@Component
public class RetrySleeper {
    public void sleep(long millis) {
        try { Thread.sleep(millis); }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ModelCallException("模型调用重试被中断", exception, false);
        }
    }
}
