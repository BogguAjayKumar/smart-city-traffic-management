package com.smartcity.traffic.model;

/**
 * Categories of road incidents that disrupt traffic flow or close lanes.
 */
public enum IncidentType {
    ACCIDENT("Traffic Collision"),
    ROADWORK("Scheduled Roadwork"),
    FLOODING("Roadway Flooding"),
    SIGNAL_OUTAGE("Traffic Signal Outage"),
    HAZARD("Debris / Obstruction");

    private final String label;

    IncidentType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
