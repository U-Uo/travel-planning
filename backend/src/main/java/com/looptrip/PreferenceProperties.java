package com.looptrip;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "looptrip.preference")
public class PreferenceProperties {
    private boolean enabled = true;
    private int minSessions = 3;
    private int maxRecall = 8;
    private Duration decayAfter = Duration.ofDays(90);
    private double decayFactor = 0.8d;
    private double deleteThreshold = 0.35d;
    private String directory = "data/profiles";

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getMinSessions() { return minSessions; }
    public void setMinSessions(int minSessions) { this.minSessions = minSessions; }
    public int getMaxRecall() { return maxRecall; }
    public void setMaxRecall(int maxRecall) { this.maxRecall = maxRecall; }
    public Duration getDecayAfter() { return decayAfter; }
    public void setDecayAfter(Duration decayAfter) { this.decayAfter = decayAfter; }
    public double getDecayFactor() { return decayFactor; }
    public void setDecayFactor(double decayFactor) { this.decayFactor = decayFactor; }
    public double getDeleteThreshold() { return deleteThreshold; }
    public void setDeleteThreshold(double deleteThreshold) { this.deleteThreshold = deleteThreshold; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
}
