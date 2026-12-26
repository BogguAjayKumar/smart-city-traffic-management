package com.smartcity.traffic.model;

import java.util.List;

/**
 * Detailed turn-by-turn breakdown for a single road segment in a recommended route.
 */
public record RouteSegmentStep(
        String roadId,
        String roadName,
        String fromIntersectionId,
        String toIntersectionId,
        double distanceMeters,
        double estimatedSeconds,
        double freeFlowSeconds,
        double trafficDensity,
        WeatherCondition weatherCondition,
        int activeIncidentCount,
        boolean emergencyPreempted,
        List<String> advisories
) {
}
