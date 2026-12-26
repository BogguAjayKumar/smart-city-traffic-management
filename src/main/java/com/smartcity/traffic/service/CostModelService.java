package com.smartcity.traffic.service;

import com.smartcity.traffic.config.TrafficProperties;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.RoadIncident;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.RoadType;
import com.smartcity.traffic.model.VehicleClass;
import org.springframework.stereotype.Service;

/**
 * Computes realistic dynamic travel time and routing cost for road segments and intersections
 * incorporating BPR traffic density congestion, weather penalties, lane-blocking incidents,
 * and emergency green-wave preemption.
 */
@Service
public class CostModelService {

    private final TrafficProperties properties;

    public CostModelService(TrafficProperties properties) {
        this.properties = properties;
    }

    /**
     * Returns true if the vehicle class can legally and physically traverse this road segment.
     */
    public boolean isTraversable(RoadSegment segment, VehicleClass vehicleClass, boolean avoidHighways) {
        if (segment.isFullyClosed()) {
            return false;
        }
        if (avoidHighways && vehicleClass != VehicleClass.EMERGENCY && segment.getRoadType() == RoadType.HIGHWAY) {
            return false;
        }
        return true;
    }

    /**
     * Estimates actual travel time (in seconds) across the given road segment and destination intersection.
     *
     * @param segment the directed road edge
     * @param destinationIntersection the downstream intersection signal controller
     * @param vehicleClass requesting vehicle class
     * @param preemptingDispatchId optional dispatch ID if evaluating for a specific emergency dispatch
     * @return estimated travel seconds, or Double.POSITIVE_INFINITY if impassable
     */
    public double estimateSegmentTravelSeconds(
            RoadSegment segment,
            Intersection destinationIntersection,
            VehicleClass vehicleClass,
            String preemptingDispatchId) {

        if (segment.isFullyClosed()) {
            return Double.POSITIVE_INFINITY;
        }

        double freeFlowSeconds = segment.getFreeFlowSeconds();
        double effectiveDensity = computeEffectiveDensity(segment, vehicleClass);

        // BPR (Bureau of Public Roads) congestion curve: t = t0 * (1 + alpha * (v/c)^beta)
        double bprMultiplier = 1.0 + properties.getBprAlpha() * Math.pow(effectiveDensity, properties.getBprBeta());
        double weatherMultiplier = segment.getWeatherCondition().getTravelTimeMultiplier();
        double incidentMultiplier = computeIncidentMultiplier(segment, vehicleClass);
        double roadFriction = segment.getRoadType().getBaseFriction();

        double segmentTravelSeconds = freeFlowSeconds * bprMultiplier * weatherMultiplier * incidentMultiplier * roadFriction;

        // Add intersection signal delay
        double signalDelay = computeSignalDelaySeconds(segment, destinationIntersection, vehicleClass, preemptingDispatchId);

        return segmentTravelSeconds + signalDelay;
    }

    /**
     * Computes routing optimization weight (may include strategic penalties on top of physical ETA,
     * such as diverting civilian vehicles off active emergency corridors).
     */
    public double computeRoutingWeight(
            RoadSegment segment,
            Intersection destinationIntersection,
            VehicleClass vehicleClass,
            String preemptingDispatchId,
            boolean avoidHighways) {

        if (!isTraversable(segment, vehicleClass, avoidHighways)) {
            return Double.POSITIVE_INFINITY;
        }

        double travelSeconds = estimateSegmentTravelSeconds(
                segment, destinationIntersection, vehicleClass, preemptingDispatchId);

        if (Double.isInfinite(travelSeconds)) {
            return travelSeconds;
        }

        // Divert non-emergency vehicles away from active emergency corridors to keep lanes clear
        if (vehicleClass != VehicleClass.EMERGENCY && segment.isPreempted()) {
            travelSeconds *= properties.getCivilianCorridorAvoidancePenalty();
        }

        // Commercial freight prefers arterials/highways and avoids local streets when possible
        if (vehicleClass == VehicleClass.COMMERCIAL_FREIGHT && segment.getRoadType() == RoadType.LOCAL) {
            travelSeconds *= 1.35;
        }

        return travelSeconds;
    }

    private double computeEffectiveDensity(RoadSegment segment, VehicleClass vehicleClass) {
        double capacityScale = segment.getWeatherCondition().getCapacityMultiplier();
        int availableLanes = segment.getAvailableLanes();
        double laneCapacityRatio = (double) Math.max(1, availableLanes) / Math.max(1, segment.getLanes());

        double adjustedDensity = segment.getTrafficDensity() / Math.max(0.25, capacityScale * laneCapacityRatio);

        if (vehicleClass == VehicleClass.EMERGENCY) {
            // Emergency sirens + green-wave flush queues ahead, relieving congestion impact
            adjustedDensity *= (1.0 - properties.getEmergencyCongestionRelief());
        } else if (vehicleClass == VehicleClass.PUBLIC_TRANSIT && segment.getLanes() >= 3) {
            // Bus/transit priority lanes on wide arterials/highways
            adjustedDensity *= 0.85;
        }

        return Math.min(2.5, Math.max(0.0, adjustedDensity));
    }

    private double computeIncidentMultiplier(RoadSegment segment, VehicleClass vehicleClass) {
        if (segment.getActiveIncidents().isEmpty()) {
            return 1.0;
        }
        double worstMultiplier = 1.0;
        for (RoadIncident incident : segment.getActiveIncidents()) {
            double multiplier = incident.getSeverity().getDelayMultiplier();
            if (vehicleClass == VehicleClass.EMERGENCY) {
                // Emergency responders can bypass partial shoulder/lane blockages faster than civilians
                multiplier = 1.0 + (multiplier - 1.0) * 0.45;
            }
            worstMultiplier = Math.max(worstMultiplier, multiplier);
        }
        return worstMultiplier;
    }

    private double computeSignalDelaySeconds(
            RoadSegment segment,
            Intersection destinationIntersection,
            VehicleClass vehicleClass,
            String preemptingDispatchId) {
        if (destinationIntersection == null) {
            return 0.0;
        }
        double baseDelay = destinationIntersection.getIntersectionDelaySeconds();

        if (vehicleClass == VehicleClass.EMERGENCY) {
            // Green-wave preemption clears intersection signal wait to near-zero
            boolean heldByOther = destinationIntersection.isPreempted()
                    && preemptingDispatchId != null
                    && !preemptingDispatchId.equals(destinationIntersection.getPreemptedByDispatchId());
            return heldByOther ? baseDelay * 0.6 : 1.5;
        }

        // Non-emergency vehicles encountering a preempted cross-corridor experience extra red-hold delay
        if (destinationIntersection.isPreempted()
                && !segment.getId().equals(destinationIntersection.getGreenCorridorRoadId())) {
            return baseDelay * 1.65;
        }

        // Adaptive signal relief slightly reduces wait time on high-density corridors
        return switch (destinationIntersection.getSignalPhase()) {
            case ADAPTIVE_CONGESTION_RELIEF -> baseDelay * 0.82;
            case ALL_RED_SAFETY_HOLD -> baseDelay * 2.0;
            case EMERGENCY_GREEN_WAVE -> baseDelay * 0.90;
            case NORMAL_CYCLE -> baseDelay;
        };
    }
}
