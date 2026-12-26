package com.smartcity.traffic.dto;

import com.smartcity.traffic.model.RecommendedRoute;
import com.smartcity.traffic.model.VehicleClass;

import java.time.Instant;
import java.util.List;

/**
 * Response containing ranked optimized routes and network context at evaluation time.
 */
public record RouteRecommendationResponse(
        Instant computedAt,
        String originIntersectionId,
        String destinationIntersectionId,
        VehicleClass vehicleClass,
        int activeEmergencyCorridors,
        List<RecommendedRoute> routes
) {
}
