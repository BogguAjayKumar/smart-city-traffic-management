package com.smartcity.traffic.model;

/**
 * Types of emergency response vehicles eligible for dynamic corridor preemption.
 */
public enum EmergencyVehicleType {
    AMBULANCE(1.15),
    FIRE_TRUCK(1.10),
    POLICE(1.05),
    HAZMAT_RESPONSE(1.12);

    private final double baseUrgencyWeight;

    EmergencyVehicleType(double baseUrgencyWeight) {
        this.baseUrgencyWeight = baseUrgencyWeight;
    }

    public double getBaseUrgencyWeight() {
        return baseUrgencyWeight;
    }
}
