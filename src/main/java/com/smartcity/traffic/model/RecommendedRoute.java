package com.smartcity.traffic.model;

import java.util.List;

/**
 * A complete optimized path through the city network with ETA, distance, and hazard summary.
 */
public record RecommendedRoute(
        int rank,
        String routeLabel,
        VehicleClass vehicleClass,
        List<String> intersectionIds,
        List<String> roadIds,
        List<RouteSegmentStep> steps,
        double totalDistanceMeters,
        double estimatedTravelSeconds,
        double freeFlowSeconds,
        double delaySeconds,
        double averageDensity,
        int incidentCountOnRoute,
        boolean emergencyCorridorCleared,
        List<String> warnings
) {
}
