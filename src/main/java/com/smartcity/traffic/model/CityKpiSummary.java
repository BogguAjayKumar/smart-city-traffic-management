package com.smartcity.traffic.model;

/**
 * High-level real-time telemetry KPIs across the city road network.
 */
public record CityKpiSummary(
        long simulationTick,
        boolean autoSimulationRunning,
        int totalIntersections,
        int totalRoadSegments,
        double averageTrafficDensity,
        int congestedSegmentsCount,
        int closedSegmentsCount,
        int activeIncidentsCount,
        int activeEmergencyDispatchesCount,
        int preemptedSignalsCount,
        int utilizedSegmentsCount,
        double routeUtilizationPercent,
        WeatherCondition dominantWeather
) {
}
