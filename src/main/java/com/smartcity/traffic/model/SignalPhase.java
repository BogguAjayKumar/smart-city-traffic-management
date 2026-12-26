package com.smartcity.traffic.model;

/**
 * Operational mode of a smart intersection traffic signal controller.
 */
public enum SignalPhase {
    NORMAL_CYCLE,
    ADAPTIVE_CONGESTION_RELIEF,
    EMERGENCY_GREEN_WAVE,
    ALL_RED_SAFETY_HOLD
}
