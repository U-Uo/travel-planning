package com.looptrip;

import java.math.BigDecimal;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "looptrip")
public class PlanningProperties {
    private long maxTokens = 20_000;
    private Duration maxDuration = Duration.ofSeconds(45);
    private BigDecimal multiplier = new BigDecimal("1.2");
    private int sameFingerprintLimit = 2;

    public long getMaxTokens() { return maxTokens; }
    public void setMaxTokens(long value) { this.maxTokens = value; }
    public Duration getMaxDuration() { return maxDuration; }
    public void setMaxDuration(Duration value) { this.maxDuration = value; }
    public BigDecimal getMultiplier() { return multiplier; }
    public void setMultiplier(BigDecimal value) { this.multiplier = value; }
    public int getSameFingerprintLimit() { return sameFingerprintLimit; }
    public void setSameFingerprintLimit(int value) { this.sameFingerprintLimit = value; }
}
