package com.looptrip;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "looptrip.session")
public class SessionProperties {
    private int maxLive = 20;
    private Duration ttl = Duration.ofMinutes(30);

    public int getMaxLive() { return maxLive; }
    public void setMaxLive(int maxLive) { this.maxLive = maxLive; }
    public Duration getTtl() { return ttl; }
    public void setTtl(Duration ttl) { this.ttl = ttl; }
}
