package com.smartcity.traffic.model;

/**
 * Categories of system audit and decision events recorded during simulation.
 */
public enum EventType {
    SIMULATION_TICK,
    DENSITY_UPDATED,
    INCIDENT_REPORTED,
    INCIDENT_CLEARED,
    WEATHER_UPDATED,
    EMERGENCY_DISPATCHED,
    CORRIDOR_PREEMPTED,
    EMERGENCY_REROUTED,
    EMERGENCY_ARRIVED,
    EMERGENCY_CANCELLED
}
