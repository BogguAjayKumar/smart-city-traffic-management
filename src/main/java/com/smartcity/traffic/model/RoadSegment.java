package com.smartcity.traffic.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Directed road edge in the smart-city traffic graph with live density, weather, incidents,
 * and emergency preemption state.
 */
public class RoadSegment {

    private final String id;
    private final String name;
    private final String fromIntersectionId;
    private final String toIntersectionId;
    private final double distanceMeters;
    private final double baseSpeedKmh;
    private final int lanes;
    private final int capacityVehiclesPerHour;
    private final RoadType roadType;
    private final List<double[]> pathCoordinates;

    private double trafficDensity;
    private WeatherCondition weatherCondition = WeatherCondition.CLEAR;
    private final List<RoadIncident> activeIncidents = new ArrayList<>();
    private String preemptedByDispatchId;
    private int preemptionPriorityWeight;
    private boolean utilized;
    private Instant lastUpdated = Instant.now();

    public RoadSegment(
            String id,
            String name,
            String fromIntersectionId,
            String toIntersectionId,
            double distanceMeters,
            double baseSpeedKmh,
            int lanes,
            int capacityVehiclesPerHour,
            RoadType roadType,
            double initialDensity) {
        this(id, name, fromIntersectionId, toIntersectionId, distanceMeters, baseSpeedKmh,
                lanes, capacityVehiclesPerHour, roadType, initialDensity, List.of());
    }

    public RoadSegment(
            String id,
            String name,
            String fromIntersectionId,
            String toIntersectionId,
            double distanceMeters,
            double baseSpeedKmh,
            int lanes,
            int capacityVehiclesPerHour,
            RoadType roadType,
            double initialDensity,
            List<double[]> pathCoordinates) {
        this.id = id;
        this.name = name;
        this.fromIntersectionId = fromIntersectionId;
        this.toIntersectionId = toIntersectionId;
        this.distanceMeters = distanceMeters;
        this.baseSpeedKmh = baseSpeedKmh;
        this.lanes = lanes;
        this.capacityVehiclesPerHour = capacityVehiclesPerHour;
        this.roadType = roadType;
        this.trafficDensity = clampDensity(initialDensity);
        this.pathCoordinates = pathCoordinates == null ? List.of() : List.copyOf(pathCoordinates);
    }

    public static double clampDensity(double density) {
        return Math.max(0.0, Math.min(2.0, density));
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getFromIntersectionId() {
        return fromIntersectionId;
    }

    public String getToIntersectionId() {
        return toIntersectionId;
    }

    public double getDistanceMeters() {
        return distanceMeters;
    }

    public double getBaseSpeedKmh() {
        return baseSpeedKmh;
    }

    public int getLanes() {
        return lanes;
    }

    public int getCapacityVehiclesPerHour() {
        return capacityVehiclesPerHour;
    }

    public RoadType getRoadType() {
        return roadType;
    }

    public List<double[]> getPathCoordinates() {
        return pathCoordinates;
    }

    public double getTrafficDensity() {
        return trafficDensity;
    }

    public void setTrafficDensity(double trafficDensity) {
        this.trafficDensity = clampDensity(trafficDensity);
        this.lastUpdated = Instant.now();
    }

    public WeatherCondition getWeatherCondition() {
        return weatherCondition;
    }

    public void setWeatherCondition(WeatherCondition weatherCondition) {
        this.weatherCondition = weatherCondition;
        this.lastUpdated = Instant.now();
    }

    public List<RoadIncident> getActiveIncidents() {
        return activeIncidents;
    }

    public String getPreemptedByDispatchId() {
        return preemptedByDispatchId;
    }

    public void setPreemptedByDispatchId(String preemptedByDispatchId) {
        this.preemptedByDispatchId = preemptedByDispatchId;
        this.lastUpdated = Instant.now();
    }

    public int getPreemptionPriorityWeight() {
        return preemptionPriorityWeight;
    }

    public void setPreemptionPriorityWeight(int preemptionPriorityWeight) {
        this.preemptionPriorityWeight = preemptionPriorityWeight;
    }

    public Instant getLastUpdated() {
        return lastUpdated;
    }

    public boolean isFullyClosed() {
        if (activeIncidents.isEmpty()) {
            return false;
        }
        int totalBlocked = activeIncidents.stream().mapToInt(RoadIncident::getBlockedLanes).sum();
        return totalBlocked >= lanes || activeIncidents.stream().anyMatch(RoadIncident::isFullClosure);
    }

    public int getAvailableLanes() {
        int blocked = activeIncidents.stream().mapToInt(RoadIncident::getBlockedLanes).sum();
        return Math.max(0, lanes - blocked);
    }

    public boolean isPreempted() {
        return preemptedByDispatchId != null;
    }

    public boolean isUtilized() {
        return utilized;
    }

    public void setUtilized(boolean utilized) {
        this.utilized = utilized;
    }

    public double getFreeFlowSeconds() {
        double metersPerSecond = (baseSpeedKmh * 1000.0) / 3600.0;
        return distanceMeters / metersPerSecond;
    }

    public RoadSegment copy() {
        RoadSegment copy = new RoadSegment(
                id,
                name,
                fromIntersectionId,
                toIntersectionId,
                distanceMeters,
                baseSpeedKmh,
                lanes,
                capacityVehiclesPerHour,
                roadType,
                trafficDensity,
                pathCoordinates
        );
        copy.weatherCondition = this.weatherCondition;
        for (RoadIncident incident : this.activeIncidents) {
            copy.activeIncidents.add(incident.copy());
        }
        copy.preemptedByDispatchId = this.preemptedByDispatchId;
        copy.preemptionPriorityWeight = this.preemptionPriorityWeight;
        copy.utilized = this.utilized;
        copy.lastUpdated = this.lastUpdated;
        return copy;
    }
}
