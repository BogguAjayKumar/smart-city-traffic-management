package com.smartcity.traffic.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents an active or completed emergency vehicle dispatch and its dynamically managed corridor.
 */
public class EmergencyDispatch {

    private final String dispatchId;
    private final String vehicleId;
    private final EmergencyVehicleType vehicleType;
    private final EmergencyPriority priority;
    private final String originIntersectionId;
    private final String destinationIntersectionId;
    private final Instant requestedAt;
    private final String notes;

    private String currentIntersectionId;
    private DispatchStatus status;
    private List<String> assignedRoadIds = new ArrayList<>();
    private List<String> assignedIntersectionIds = new ArrayList<>();
    private int currentStepIndex = 0;
    private double estimatedArrivalSeconds;
    private double normalTravelSeconds;
    private double timeSavedSeconds;
    private int preemptedSignalCount;
    private int rerouteCount;
    private Instant lastUpdated;
    private Instant completedAt;

    public EmergencyDispatch(
            String dispatchId,
            String vehicleId,
            EmergencyVehicleType vehicleType,
            EmergencyPriority priority,
            String originIntersectionId,
            String destinationIntersectionId,
            String notes) {
        this.dispatchId = dispatchId;
        this.vehicleId = vehicleId;
        this.vehicleType = vehicleType;
        this.priority = priority;
        this.originIntersectionId = originIntersectionId;
        this.destinationIntersectionId = destinationIntersectionId;
        this.currentIntersectionId = originIntersectionId;
        this.notes = notes;
        this.requestedAt = Instant.now();
        this.lastUpdated = this.requestedAt;
        this.status = DispatchStatus.PREEMPTING_CORRIDOR;
    }

    public double computeDynamicPriorityScore(Instant now) {
        long elapsedSeconds = Math.max(0, now.getEpochSecond() - requestedAt.getEpochSecond());
        double agingBoost = Math.min(25.0, elapsedSeconds * 0.25);
        return (priority.getWeight() * vehicleType.getBaseUrgencyWeight()) + agingBoost;
    }

    public String getDispatchId() {
        return dispatchId;
    }

    public String getVehicleId() {
        return vehicleId;
    }

    public EmergencyVehicleType getVehicleType() {
        return vehicleType;
    }

    public EmergencyPriority getPriority() {
        return priority;
    }

    public String getOriginIntersectionId() {
        return originIntersectionId;
    }

    public String getDestinationIntersectionId() {
        return destinationIntersectionId;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public String getNotes() {
        return notes;
    }

    public String getCurrentIntersectionId() {
        return currentIntersectionId;
    }

    public void setCurrentIntersectionId(String currentIntersectionId) {
        this.currentIntersectionId = currentIntersectionId;
        this.lastUpdated = Instant.now();
    }

    public DispatchStatus getStatus() {
        return status;
    }

    public void setStatus(DispatchStatus status) {
        this.status = status;
        this.lastUpdated = Instant.now();
    }

    public List<String> getAssignedRoadIds() {
        return assignedRoadIds;
    }

    public void setAssignedRoadIds(List<String> assignedRoadIds) {
        this.assignedRoadIds = new ArrayList<>(assignedRoadIds);
        this.lastUpdated = Instant.now();
    }

    public List<String> getAssignedIntersectionIds() {
        return assignedIntersectionIds;
    }

    public void setAssignedIntersectionIds(List<String> assignedIntersectionIds) {
        this.assignedIntersectionIds = new ArrayList<>(assignedIntersectionIds);
        this.lastUpdated = Instant.now();
    }

    public int getCurrentStepIndex() {
        return currentStepIndex;
    }

    public void setCurrentStepIndex(int currentStepIndex) {
        this.currentStepIndex = currentStepIndex;
        this.lastUpdated = Instant.now();
    }

    public double getEstimatedArrivalSeconds() {
        return estimatedArrivalSeconds;
    }

    public void setEstimatedArrivalSeconds(double estimatedArrivalSeconds) {
        this.estimatedArrivalSeconds = estimatedArrivalSeconds;
    }

    public double getNormalTravelSeconds() {
        return normalTravelSeconds;
    }

    public void setNormalTravelSeconds(double normalTravelSeconds) {
        this.normalTravelSeconds = normalTravelSeconds;
    }

    public double getTimeSavedSeconds() {
        return timeSavedSeconds;
    }

    public void setTimeSavedSeconds(double timeSavedSeconds) {
        this.timeSavedSeconds = timeSavedSeconds;
    }

    public int getPreemptedSignalCount() {
        return preemptedSignalCount;
    }

    public void setPreemptedSignalCount(int preemptedSignalCount) {
        this.preemptedSignalCount = preemptedSignalCount;
    }

    public int getRerouteCount() {
        return rerouteCount;
    }

    public void incrementRerouteCount() {
        this.rerouteCount++;
        this.lastUpdated = Instant.now();
    }

    public Instant getLastUpdated() {
        return lastUpdated;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
        this.lastUpdated = Instant.now();
    }

    public boolean isActive() {
        return status != DispatchStatus.ARRIVED && status != DispatchStatus.CANCELLED;
    }

    public EmergencyDispatch copy() {
        EmergencyDispatch copy = new EmergencyDispatch(
                dispatchId,
                vehicleId,
                vehicleType,
                priority,
                originIntersectionId,
                destinationIntersectionId,
                notes
        );
        copy.currentIntersectionId = this.currentIntersectionId;
        copy.status = this.status;
        copy.assignedRoadIds = new ArrayList<>(this.assignedRoadIds);
        copy.assignedIntersectionIds = new ArrayList<>(this.assignedIntersectionIds);
        copy.currentStepIndex = this.currentStepIndex;
        copy.estimatedArrivalSeconds = this.estimatedArrivalSeconds;
        copy.normalTravelSeconds = this.normalTravelSeconds;
        copy.timeSavedSeconds = this.timeSavedSeconds;
        copy.preemptedSignalCount = this.preemptedSignalCount;
        copy.rerouteCount = this.rerouteCount;
        copy.lastUpdated = this.lastUpdated;
        copy.completedAt = this.completedAt;
        return copy;
    }
}
