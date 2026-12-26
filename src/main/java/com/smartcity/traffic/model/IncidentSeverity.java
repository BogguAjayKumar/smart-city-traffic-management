package com.smartcity.traffic.model;

/**
 * Severity levels governing travel-time penalties and emergency avoidance behavior.
 */
public enum IncidentSeverity {
    LOW(1.15),
    MEDIUM(1.40),
    HIGH(1.85),
    CRITICAL(3.00);

    private final double delayMultiplier;

    IncidentSeverity(double delayMultiplier) {
        this.delayMultiplier = delayMultiplier;
    }

    public double getDelayMultiplier() {
        return delayMultiplier;
    }
}
