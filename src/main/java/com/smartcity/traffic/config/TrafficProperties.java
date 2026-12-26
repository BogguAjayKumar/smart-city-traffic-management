package com.smartcity.traffic.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties controlling traffic cost modeling and simulation ticks.
 */
@ConfigurationProperties(prefix = "smartcity.simulation")
public class TrafficProperties {

    private boolean autoTickEnabled = true;
    private long tickIntervalMs = 5000;
    private double bprAlpha = 0.15;
    private double bprBeta = 4.0;
    private double emergencyCongestionRelief = 0.65;
    private double civilianCorridorAvoidancePenalty = 1.45;

    public boolean isAutoTickEnabled() {
        return autoTickEnabled;
    }

    public void setAutoTickEnabled(boolean autoTickEnabled) {
        this.autoTickEnabled = autoTickEnabled;
    }

    public long getTickIntervalMs() {
        return tickIntervalMs;
    }

    public void setTickIntervalMs(long tickIntervalMs) {
        this.tickIntervalMs = tickIntervalMs;
    }

    public double getBprAlpha() {
        return bprAlpha;
    }

    public void setBprAlpha(double bprAlpha) {
        this.bprAlpha = bprAlpha;
    }

    public double getBprBeta() {
        return bprBeta;
    }

    public void setBprBeta(double bprBeta) {
        this.bprBeta = bprBeta;
    }

    public double getEmergencyCongestionRelief() {
        return emergencyCongestionRelief;
    }

    public void setEmergencyCongestionRelief(double emergencyCongestionRelief) {
        this.emergencyCongestionRelief = emergencyCongestionRelief;
    }

    public double getCivilianCorridorAvoidancePenalty() {
        return civilianCorridorAvoidancePenalty;
    }

    public void setCivilianCorridorAvoidancePenalty(double civilianCorridorAvoidancePenalty) {
        this.civilianCorridorAvoidancePenalty = civilianCorridorAvoidancePenalty;
    }
}
