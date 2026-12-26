package com.smartcity.traffic.model;

/**
 * Priority tiers for emergency vehicle signal preemption and corridor arbitration.
 */
public enum EmergencyPriority {
    CRITICAL_LIFE_THREAT(100),
    HIGH(70),
    MEDIUM(40);

    private final int weight;

    EmergencyPriority(int weight) {
        this.weight = weight;
    }

    public int getWeight() {
        return weight;
    }
}
