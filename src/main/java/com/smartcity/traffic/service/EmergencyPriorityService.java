package com.smartcity.traffic.service;

import com.smartcity.traffic.dto.EmergencyDispatchRequest;
import com.smartcity.traffic.exception.NoRouteAvailableException;
import com.smartcity.traffic.exception.ResourceNotFoundException;
import com.smartcity.traffic.model.DispatchStatus;
import com.smartcity.traffic.model.EmergencyDispatch;
import com.smartcity.traffic.model.EventType;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.RecommendedRoute;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.SignalPhase;
import com.smartcity.traffic.model.VehicleClass;
import com.smartcity.traffic.repository.CityNetworkRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Manages emergency vehicle dispatch requests, priority-based green-wave signal preemption,
 * conflict arbitration across concurrent emergencies, and automatic dynamic rerouting.
 */
@Service
public class EmergencyPriorityService {

    private final CityNetworkRepository repository;
    private final RouteOptimizationService routeOptimizationService;
    private final CostModelService costModelService;

    public EmergencyPriorityService(
            CityNetworkRepository repository,
            RouteOptimizationService routeOptimizationService,
            CostModelService costModelService) {
        this.repository = repository;
        this.routeOptimizationService = routeOptimizationService;
        this.costModelService = costModelService;
    }

    /**
     * Lists all emergency dispatches ordered by active status and priority.
     */
    public List<EmergencyDispatch> listDispatches() {
        return repository.read(() -> repository.getDispatchesInternal().values().stream()
                .map(EmergencyDispatch::copy)
                .sorted(Comparator.comparing(EmergencyDispatch::isActive).reversed()
                        .thenComparing(d -> d.getPriority().getWeight(), Comparator.reverseOrder())
                        .thenComparing(EmergencyDispatch::getRequestedAt).reversed())
                .toList());
    }

    /**
     * Creates a new emergency dispatch, computes an emergency-optimized route,
     * and dynamically allocates signal/corridor preemption by priority.
     */
    public EmergencyDispatch dispatchEmergencyVehicle(EmergencyDispatchRequest request) {
        return repository.write(() -> {
            Map<String, Intersection> intersections = repository.getIntersectionsInternal();
            if (!intersections.containsKey(request.originIntersectionId())) {
                throw new ResourceNotFoundException("Origin intersection not found: " + request.originIntersectionId());
            }
            if (!intersections.containsKey(request.destinationIntersectionId())) {
                throw new ResourceNotFoundException("Destination intersection not found: " + request.destinationIntersectionId());
            }

            String dispatchId = String.format("EMG-%03d", repository.nextDispatchNumber());
            EmergencyDispatch dispatch = new EmergencyDispatch(
                    dispatchId,
                    request.vehicleId(),
                    request.vehicleType(),
                    request.priority(),
                    request.originIntersectionId(),
                    request.destinationIntersectionId(),
                    request.notes()
            );

            if (request.originIntersectionId().equals(request.destinationIntersectionId())) {
                dispatch.setStatus(DispatchStatus.ARRIVED);
                dispatch.setCompletedAt(Instant.now());
                dispatch.setAssignedIntersectionIds(List.of(request.originIntersectionId()));
                repository.getDispatchesInternal().put(dispatchId, dispatch);
                repository.recordEvent(EventType.EMERGENCY_DISPATCHED, dispatchId,
                        "Emergency unit " + request.vehicleId() + " already at destination " + request.destinationIntersectionId());
                return dispatch.copy();
            }

            assignEmergencyRouteInternal(dispatch, false);
            repository.getDispatchesInternal().put(dispatchId, dispatch);
            reconcileAllPreemptionsInternal();

            repository.recordEvent(
                    EventType.EMERGENCY_DISPATCHED,
                    dispatchId,
                    String.format("Dispatched %s (%s, %s) from %s -> %s via %s (ETA %.1fs, %.1fs saved)",
                            dispatch.getVehicleId(),
                            dispatch.getVehicleType(),
                            dispatch.getPriority(),
                            dispatch.getOriginIntersectionId(),
                            dispatch.getDestinationIntersectionId(),
                            String.join(" -> ", dispatch.getAssignedIntersectionIds()),
                            dispatch.getEstimatedArrivalSeconds(),
                            dispatch.getTimeSavedSeconds())
            );

            return dispatch.copy();
        });
    }

    /**
     * Marks an active dispatch as completed/arrived and immediately releases its corridor preemptions.
     */
    public EmergencyDispatch completeDispatch(String dispatchId) {
        return repository.write(() -> {
            EmergencyDispatch dispatch = getDispatchOrThrow(dispatchId);
            if (!dispatch.isActive()) {
                return dispatch.copy();
            }
            dispatch.setCurrentIntersectionId(dispatch.getDestinationIntersectionId());
            dispatch.setCurrentStepIndex(dispatch.getAssignedRoadIds().size());
            dispatch.setEstimatedArrivalSeconds(0.0);
            dispatch.setStatus(DispatchStatus.ARRIVED);
            dispatch.setCompletedAt(Instant.now());
            reconcileAllPreemptionsInternal();

            repository.recordEvent(
                    EventType.EMERGENCY_ARRIVED,
                    dispatchId,
                    "Emergency unit " + dispatch.getVehicleId() + " arrived at " + dispatch.getDestinationIntersectionId()
                            + "; green-wave corridor released"
            );
            return dispatch.copy();
        });
    }

    /**
     * Cancels an active dispatch and releases its held signal preemptions.
     */
    public EmergencyDispatch cancelDispatch(String dispatchId) {
        return repository.write(() -> {
            EmergencyDispatch dispatch = getDispatchOrThrow(dispatchId);
            if (!dispatch.isActive()) {
                return dispatch.copy();
            }
            dispatch.setStatus(DispatchStatus.CANCELLED);
            dispatch.setCompletedAt(Instant.now());
            reconcileAllPreemptionsInternal();

            repository.recordEvent(
                    EventType.EMERGENCY_CANCELLED,
                    dispatchId,
                    "Emergency dispatch " + dispatchId + " (" + dispatch.getVehicleId() + ") cancelled"
            );
            return dispatch.copy();
        });
    }

    /**
     * Re-evaluates all active emergency dispatches (e.g., after an incident or severe weather update)
     * and dynamically reroutes any affected corridor. Must be called inside repository write lock or standalone.
     */
    public void reevaluateActiveDispatchesInternal() {
        List<EmergencyDispatch> active = sortedActiveDispatchesInternal();
        for (EmergencyDispatch dispatch : active) {
            if (dispatch.getCurrentIntersectionId().equals(dispatch.getDestinationIntersectionId())) {
                continue;
            }
            List<String> previousRoads = List.copyOf(dispatch.getAssignedRoadIds());
            try {
                assignEmergencyRouteInternal(dispatch, true);
                if (!previousRoads.equals(dispatch.getAssignedRoadIds())) {
                    dispatch.incrementRerouteCount();
                    repository.recordEvent(
                            EventType.EMERGENCY_REROUTED,
                            dispatch.getDispatchId(),
                            "Dynamically rerouted " + dispatch.getVehicleId() + " from "
                                    + dispatch.getCurrentIntersectionId() + " -> " + dispatch.getDestinationIntersectionId()
                                    + " via " + String.join(" -> ", dispatch.getAssignedIntersectionIds())
                    );
                }
            } catch (NoRouteAvailableException ex) {
                dispatch.setAssignedRoadIds(List.of());
                dispatch.setAssignedIntersectionIds(List.of(dispatch.getCurrentIntersectionId()));
                dispatch.setCurrentStepIndex(0);
                dispatch.setEstimatedArrivalSeconds(0.0);
                dispatch.setStatus(DispatchStatus.QUEUED_FOR_PREEMPTION);
                repository.recordEvent(
                        EventType.EMERGENCY_REROUTED,
                        dispatch.getDispatchId(),
                        "Emergency unit " + dispatch.getVehicleId()
                                + " held at " + dispatch.getCurrentIntersectionId()
                                + " — awaiting corridor clearance (" + ex.getMessage() + ")"
                );
            }
        }
        reconcileAllPreemptionsInternal();
    }

    /**
     * Advances active emergency vehicles one simulation hop along their assigned corridor
     * and reconciles green-wave preemptions. Called inside repository write lock during simulation ticks.
     */
    public void advanceActiveDispatchesOneTickInternal() {
        List<EmergencyDispatch> active = sortedActiveDispatchesInternal();
        for (EmergencyDispatch dispatch : active) {
            if (dispatch.getStatus() == DispatchStatus.QUEUED_FOR_PREEMPTION) {
                if (dispatch.getAssignedRoadIds().isEmpty()
                        && !dispatch.getCurrentIntersectionId().equals(dispatch.getDestinationIntersectionId())) {
                    try {
                        assignEmergencyRouteInternal(dispatch, true);
                        dispatch.incrementRerouteCount();
                    } catch (NoRouteAvailableException ignored) {
                        // Still blocked; keep waiting for road clearance
                    }
                }
                continue;
            }

            List<String> roadIds = dispatch.getAssignedRoadIds();
            int nextIndex = dispatch.getCurrentStepIndex() + 1;

            if (nextIndex >= roadIds.size()) {
                dispatch.setCurrentIntersectionId(dispatch.getDestinationIntersectionId());
                dispatch.setCurrentStepIndex(roadIds.size());
                dispatch.setEstimatedArrivalSeconds(0.0);
                dispatch.setStatus(DispatchStatus.ARRIVED);
                dispatch.setCompletedAt(Instant.now());
                repository.recordEvent(
                        EventType.EMERGENCY_ARRIVED,
                        dispatch.getDispatchId(),
                        "Emergency unit " + dispatch.getVehicleId() + " reached destination "
                                + dispatch.getDestinationIntersectionId()
                );
                continue;
            }

            String traversedRoadId = roadIds.get(dispatch.getCurrentStepIndex());
            RoadSegment traversedRoad = repository.getRoadSegmentsInternal().get(traversedRoadId);
            if (traversedRoad != null) {
                dispatch.setCurrentIntersectionId(traversedRoad.getToIntersectionId());
            }
            dispatch.setCurrentStepIndex(nextIndex);
            dispatch.setStatus(DispatchStatus.EN_ROUTE);
            updateRemainingEtaInternal(dispatch);
        }
        reconcileAllPreemptionsInternal();
    }

    /**
     * Recomputes green-wave intersection & road segment preemptions across all active dispatches
     * in descending order of dynamic priority score so higher-priority vehicles win contested hubs.
     */
    public void reconcileAllPreemptionsInternal() {
        Map<String, Intersection> intersections = repository.getIntersectionsInternal();
        Map<String, RoadSegment> roads = repository.getRoadSegmentsInternal();

        // Clear all existing preemptions first
        for (Intersection intersection : intersections.values()) {
            if (intersection.getSignalPhase() == SignalPhase.EMERGENCY_GREEN_WAVE) {
                intersection.setSignalPhase(SignalPhase.NORMAL_CYCLE);
            }
            intersection.setPreemptedByDispatchId(null);
            intersection.setGreenCorridorRoadId(null);
        }
        for (RoadSegment road : roads.values()) {
            road.setPreemptedByDispatchId(null);
            road.setPreemptionPriorityWeight(0);
        }

        List<EmergencyDispatch> orderedActive = sortedActiveDispatchesInternal();
        for (EmergencyDispatch dispatch : orderedActive) {
            List<String> roadIds = dispatch.getAssignedRoadIds();
            int startStep = Math.max(0, dispatch.getCurrentStepIndex());
            int heldSignals = 0;
            boolean blockedByHigherPriority = false;
            boolean nextHopBlockedByHigherPriority = false;

            for (int i = startStep; i < roadIds.size(); i++) {
                String roadId = roadIds.get(i);
                RoadSegment road = roads.get(roadId);
                if (road == null) {
                    continue;
                }

                if (road.getPreemptedByDispatchId() == null) {
                    road.setPreemptedByDispatchId(dispatch.getDispatchId());
                    road.setPreemptionPriorityWeight(dispatch.getPriority().getWeight());
                } else if (!road.getPreemptedByDispatchId().equals(dispatch.getDispatchId())) {
                    blockedByHigherPriority = true;
                    if (i == startStep) {
                        nextHopBlockedByHigherPriority = true;
                    }
                }

                Intersection targetNode = intersections.get(road.getToIntersectionId());
                if (targetNode != null) {
                    if (targetNode.getPreemptedByDispatchId() == null) {
                        targetNode.setSignalPhase(SignalPhase.EMERGENCY_GREEN_WAVE);
                        targetNode.setPreemptedByDispatchId(dispatch.getDispatchId());
                        targetNode.setGreenCorridorRoadId(road.getId());
                        heldSignals++;
                    } else if (!targetNode.getPreemptedByDispatchId().equals(dispatch.getDispatchId())) {
                        blockedByHigherPriority = true;
                        if (i == startStep) {
                            nextHopBlockedByHigherPriority = true;
                        }
                    }
                }
            }

            dispatch.setPreemptedSignalCount(heldSignals);
            if (dispatch.isActive()) {
                if (roadIds.isEmpty() || nextHopBlockedByHigherPriority || (blockedByHigherPriority && heldSignals == 0)) {
                    dispatch.setStatus(DispatchStatus.QUEUED_FOR_PREEMPTION);
                } else if (dispatch.getCurrentStepIndex() == 0) {
                    dispatch.setStatus(DispatchStatus.PREEMPTING_CORRIDOR);
                } else {
                    dispatch.setStatus(DispatchStatus.EN_ROUTE);
                }
            }
        }
    }

    private void assignEmergencyRouteInternal(EmergencyDispatch dispatch, boolean rerouteFromCurrent) {
        String startIntersection = rerouteFromCurrent
                ? dispatch.getCurrentIntersectionId()
                : dispatch.getOriginIntersectionId();

        RecommendedRoute emergencyRoute = routeOptimizationService.findSingleBestRouteInternal(
                startIntersection,
                dispatch.getDestinationIntersectionId(),
                VehicleClass.EMERGENCY,
                dispatch.getDispatchId(),
                false
        );

        RecommendedRoute civilianBaseline = routeOptimizationService.findSingleBestRouteInternal(
                startIntersection,
                dispatch.getDestinationIntersectionId(),
                VehicleClass.CIVILIAN,
                null,
                false
        );

        dispatch.setAssignedRoadIds(emergencyRoute.roadIds());
        dispatch.setAssignedIntersectionIds(emergencyRoute.intersectionIds());
        repository.markRoadsUtilizedInternal(emergencyRoute.roadIds());
        dispatch.setCurrentStepIndex(0);
        dispatch.setEstimatedArrivalSeconds(emergencyRoute.estimatedTravelSeconds());
        dispatch.setNormalTravelSeconds(civilianBaseline.estimatedTravelSeconds());
        double saved = Math.max(0.0, civilianBaseline.estimatedTravelSeconds() - emergencyRoute.estimatedTravelSeconds());
        dispatch.setTimeSavedSeconds(Math.round(saved * 10.0) / 10.0);
    }

    private void updateRemainingEtaInternal(EmergencyDispatch dispatch) {
        Map<String, RoadSegment> roads = repository.getRoadSegmentsInternal();
        Map<String, Intersection> intersections = repository.getIntersectionsInternal();
        List<String> roadIds = dispatch.getAssignedRoadIds();

        double remainingEmergencySeconds = 0.0;
        for (int i = dispatch.getCurrentStepIndex(); i < roadIds.size(); i++) {
            RoadSegment road = roads.get(roadIds.get(i));
            if (road == null) {
                continue;
            }
            Intersection next = intersections.get(road.getToIntersectionId());
            remainingEmergencySeconds += costModelService.estimateSegmentTravelSeconds(
                    road, next, VehicleClass.EMERGENCY, dispatch.getDispatchId());
        }
        dispatch.setEstimatedArrivalSeconds(Math.round(remainingEmergencySeconds * 10.0) / 10.0);
    }

    private List<EmergencyDispatch> sortedActiveDispatchesInternal() {
        Instant now = Instant.now();
        List<EmergencyDispatch> active = new ArrayList<>();
        for (EmergencyDispatch dispatch : repository.getDispatchesInternal().values()) {
            if (dispatch.isActive()) {
                active.add(dispatch);
            }
        }
        active.sort(Comparator
                .comparingDouble((EmergencyDispatch d) -> d.computeDynamicPriorityScore(now))
                .reversed()
                .thenComparing(EmergencyDispatch::getRequestedAt));
        return active;
    }

    private EmergencyDispatch getDispatchOrThrow(String dispatchId) {
        EmergencyDispatch dispatch = repository.getDispatchesInternal().get(dispatchId);
        if (dispatch == null) {
            throw new ResourceNotFoundException("Emergency dispatch not found: " + dispatchId);
        }
        return dispatch;
    }
}
