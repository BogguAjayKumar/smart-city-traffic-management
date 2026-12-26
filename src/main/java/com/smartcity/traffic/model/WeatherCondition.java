package com.smartcity.traffic.model;

/**
 * Weather conditions affecting road friction, visibility, and safe travel speed.
 */
public enum WeatherCondition {
    CLEAR(1.00, 1.00, "Clear sky, nominal road grip"),
    RAIN(1.18, 0.92, "Wet pavement, moderate speed reduction"),
    HEAVY_RAIN(1.42, 0.78, "Standing water and reduced visibility"),
    FOG(1.36, 0.85, "Low visibility caution"),
    SNOW(1.58, 0.70, "Snow accumulation reducing lane capacity"),
    ICE(1.90, 0.55, "Black ice hazard, severe braking penalty"),
    STORM(1.75, 0.65, "High winds and heavy precipitation");

    private final double travelTimeMultiplier;
    private final double capacityMultiplier;
    private final String advisory;

    WeatherCondition(double travelTimeMultiplier, double capacityMultiplier, String advisory) {
        this.travelTimeMultiplier = travelTimeMultiplier;
        this.capacityMultiplier = capacityMultiplier;
        this.advisory = advisory;
    }

    public double getTravelTimeMultiplier() {
        return travelTimeMultiplier;
    }

    public double getCapacityMultiplier() {
        return capacityMultiplier;
    }

    public String getAdvisory() {
        return advisory;
    }
}
