package com.smartcity.traffic.model;

import java.time.Instant;
import java.util.List;

/**
 * Consistent read-only snapshot of the entire smart-city traffic system state.
 */
public record CityNetworkSnapshot(
        Instant capturedAt,
        CityKpiSummary kpis,
        List<Intersection> intersections,
        List<RoadSegment> roadSegments,
        List<RoadIncident> activeIncidents,
        List<EmergencyDispatch> emergencyDispatches,
        List<TrafficEvent> recentEvents
) {
}
