package com.looptrip;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "looptrip.facts")
public class PlanningFactProperties {
    private Duration nodeTimeout = Duration.ofSeconds(5);
    private Duration groupTimeout = Duration.ofSeconds(10);
    private int poolSize = 4;
    private int queueCapacity = 16;

    public Duration getNodeTimeout() { return nodeTimeout; }
    public void setNodeTimeout(Duration nodeTimeout) { this.nodeTimeout = nodeTimeout; }
    public Duration getGroupTimeout() { return groupTimeout; }
    public void setGroupTimeout(Duration groupTimeout) { this.groupTimeout = groupTimeout; }
    public int getPoolSize() { return poolSize; }
    public void setPoolSize(int poolSize) { this.poolSize = poolSize; }
    public int getQueueCapacity() { return queueCapacity; }
    public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
}
