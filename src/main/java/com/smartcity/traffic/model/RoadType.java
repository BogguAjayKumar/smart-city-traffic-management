package com.smartcity.traffic.model;

/**
 * Classification of urban road segments.
 */
public enum RoadType {
    HIGHWAY(1.0, true),
    ARTERIAL(1.05, true),
    COLLECTOR(1.12, true),
    LOCAL(1.22, false);

    private final double baseFriction;
    private final boolean emergencyCorridorPreferred;

    RoadType(double baseFriction, boolean emergencyCorridorPreferred) {
        this.baseFriction = baseFriction;
        this.emergencyCorridorPreferred = emergencyCorridorPreferred;
    }

    public double getBaseFriction() {
        return baseFriction;
    }

    public boolean isEmergencyCorridorPreferred() {
        return emergencyCorridorPreferred;
    }
}
