package com.smartcity.traffic.service;

import com.smartcity.traffic.dto.RouteRecommendationResponse;
import com.smartcity.traffic.dto.RouteRequest;
import com.smartcity.traffic.exception.NoRouteAvailableException;
import com.smartcity.traffic.exception.ResourceNotFoundException;
import com.smartcity.traffic.model.EmergencyDispatch;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.RecommendedRoute;
import com.smartcity.traffic.model.RoadIncident;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.RouteSegmentStep;
import com.smartcity.traffic.model.VehicleClass;
import com.smartcity.traffic.model.WeatherCondition;
import com.smartcity.traffic.repository.CityNetworkRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Computes optimal and diverse alternative routes across the live traffic graph using
 * Dijkstra's algorithm coupled with dynamic BPR congestion, weather, incident, and preemption costs.
 */
@Service
public class RouteOptimizationService {

    private final CityNetworkRepository repository;
    private final CostModelService costModelService;

    public RouteOptimizationService(CityNetworkRepository repository, CostModelService costModelService) {
        this.repository = repository;
        this.costModelService = costModelService;
    }

    /**
     * Computes ranked route recommendations for the requested origin, destination, and vehicle class.
     */
    public RouteRecommendationResponse recommendRoutes(RouteRequest request) {
        RouteRecommendationResponse response = repository.read(() -> {
            validateEndpointsInternal(request.originIntersectionId(), request.destinationIntersectionId());

            int maxAlternatives = request.resolvedMaxAlternatives();
            boolean avoidHighways = request.resolvedAvoidHighways();
            List<RecommendedRoute> routes = findDiverseRoutesInternal(
                    request.originIntersectionId(),
                    request.destinationIntersectionId(),
                    request.vehicleClass(),
                    null,
                    avoidHighways,
                    maxAlternatives
            );

            if (routes.isEmpty()) {
                throw new NoRouteAvailableException(
                        "No traversable route found from " + request.originIntersectionId()
                                + " to " + request.destinationIntersectionId()
                                + " due to active road closures or restrictions.");
            }

            int activeEmergencyCorridors = (int) repository.getDispatchesInternal().values().stream()
                    .filter(EmergencyDispatch::isActive)
                    .count();

            return new RouteRecommendationResponse(
                    Instant.now(),
                    request.originIntersectionId(),
                    request.destinationIntersectionId(),
                    request.vehicleClass(),
                    activeEmergencyCorridors,
                    routes
            );
        });

        repository.writeVoid(() -> {
            for (RecommendedRoute route : response.routes()) {
                repository.markRoadsUtilizedInternal(route.roadIds());
            }
        });
        return response;
    }

    /**
     * Finds the single best route inside an already-locked repository context.
     */
    public RecommendedRoute findSingleBestRouteInternal(
            String originId,
            String destinationId,
            VehicleClass vehicleClass,
            String dispatchId,
            boolean avoidHighways) {
        validateEndpointsInternal(originId, destinationId);
        List<RecommendedRoute> routes = findDiverseRoutesInternal(
                originId, destinationId, vehicleClass, dispatchId, avoidHighways, 1);
        if (routes.isEmpty()) {
            throw new NoRouteAvailableException(
                    "No traversable route available from " + originId + " to " + destinationId);
        }
        return routes.getFirst();
    }

    /**
     * Computes up to {@code maxRoutes} diverse routes by iteratively penalizing edges used in
     * previously discovered corridors and ranking unique paths by true estimated travel time.
     */
    public List<RecommendedRoute> findDiverseRoutesInternal(
            String originId,
            String destinationId,
            VehicleClass vehicleClass,
            String dispatchId,
            boolean avoidHighways,
            int maxRoutes) {

        if (originId.equals(destinationId)) {
            return List.of(new RecommendedRoute(
                    1,
                    "Direct Arrival (Same Intersection)",
                    vehicleClass,
                    List.of(originId),
                    List.of(),
                    List.of(),
                    0.0,
                    0.0,
                    0.0,
                    0.0,
                    0.0,
                    0,
                    vehicleClass == VehicleClass.EMERGENCY,
                    List.of()
            ));
        }

        Map<String, Double> edgePenalties = new HashMap<>();
        Map<String, Double> nodePenalties = new HashMap<>();
        Set<List<String>> seenRoadSequences = new HashSet<>();
        List<RecommendedRoute> candidates = new ArrayList<>();

        int maxAttempts = maxRoutes * 6;
        for (int attempt = 0; attempt < maxAttempts && candidates.size() < maxRoutes; attempt++) {
            List<RoadSegment> pathSegments = runDijkstra(
                    originId, destinationId, vehicleClass, dispatchId, avoidHighways,
                    edgePenalties, nodePenalties);

            if (pathSegments.isEmpty()) {
                break;
            }

            List<String> roadIds = pathSegments.stream().map(RoadSegment::getId).toList();
            if (seenRoadSequences.add(roadIds)) {
                candidates.add(buildRecommendedRoute(
                        candidates.size() + 1,
                        pathSegments,
                        vehicleClass,
                        dispatchId
                ));
            }

            // Strongly penalize edges and intermediate hubs of discovered routes to utilize distinct corridors
            for (RoadSegment segment : pathSegments) {
                edgePenalties.merge(segment.getId(), 3.5, (prev, mult) -> Math.min(500.0, prev * mult));
                if (!segment.getToIntersectionId().equals(destinationId)) {
                    nodePenalties.merge(segment.getToIntersectionId(), 1.5, (prev, mult) -> Math.min(8.0, prev * mult));
                }
            }
        }

        candidates.sort(Comparator.comparingDouble(RecommendedRoute::estimatedTravelSeconds));
        List<RecommendedRoute> ranked = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            RecommendedRoute r = candidates.get(i);
            String label = switch (i) {
                case 0 -> r.vehicleClass() == VehicleClass.EMERGENCY
                        ? "Primary Emergency Green-Wave Corridor"
                        : "Fastest Optimal Route";
                case 1 -> "Secondary Alternate Corridor";
                case 2 -> "Parallel Arterial Bypass";
                case 3 -> "Outer / Ring Corridor Bypass";
                default -> "Extended Bypass #" + (i + 1);
            };
            ranked.add(new RecommendedRoute(
                    i + 1,
                    label,
                    r.vehicleClass(),
                    r.intersectionIds(),
                    r.roadIds(),
                    r.steps(),
                    r.totalDistanceMeters(),
                    r.estimatedTravelSeconds(),
                    r.freeFlowSeconds(),
                    r.delaySeconds(),
                    r.averageDensity(),
                    r.incidentCountOnRoute(),
                    r.emergencyCorridorCleared(),
                    r.warnings()
            ));
        }
        return ranked;
    }

    private List<RoadSegment> runDijkstra(
            String originId,
            String destinationId,
            VehicleClass vehicleClass,
            String dispatchId,
            boolean avoidHighways,
            Map<String, Double> edgePenalties,
            Map<String, Double> nodePenalties) {

        Map<String, Intersection> allIntersections = repository.getIntersectionsInternal();
        Map<String, Double> bestCost = new HashMap<>();
        Map<String, RoadSegment> parentEdge = new HashMap<>();
        Set<String> settled = new HashSet<>();

        PriorityQueue<NodeCost> pq = new PriorityQueue<>(Comparator.comparingDouble(NodeCost::cost));
        bestCost.put(originId, 0.0);
        pq.add(new NodeCost(originId, 0.0));

        while (!pq.isEmpty()) {
            NodeCost current = pq.poll();
            if (!settled.add(current.intersectionId())) {
                continue;
            }
            if (current.intersectionId().equals(destinationId)) {
                break;
            }

            for (RoadSegment edge : repository.getOutgoingRoadsInternal(current.intersectionId())) {
                if (settled.contains(edge.getToIntersectionId())) {
                    continue;
                }
                Intersection nextIntersection = allIntersections.get(edge.getToIntersectionId());
                double baseWeight = costModelService.computeRoutingWeight(
                        edge, nextIntersection, vehicleClass, dispatchId, avoidHighways);

                if (Double.isInfinite(baseWeight)) {
                    continue;
                }

                double penalty = edgePenalties.getOrDefault(edge.getId(), 1.0)
                        * nodePenalties.getOrDefault(edge.getToIntersectionId(), 1.0);
                double candidateCost = current.cost() + (baseWeight * penalty);

                if (candidateCost < bestCost.getOrDefault(edge.getToIntersectionId(), Double.POSITIVE_INFINITY)) {
                    bestCost.put(edge.getToIntersectionId(), candidateCost);
                    parentEdge.put(edge.getToIntersectionId(), edge);
                    pq.add(new NodeCost(edge.getToIntersectionId(), candidateCost));
                }
            }
        }

        if (!parentEdge.containsKey(destinationId)) {
            return List.of();
        }

        List<RoadSegment> path = new ArrayList<>();
        String cursor = destinationId;
        Set<String> guard = new HashSet<>();
        while (!cursor.equals(originId)) {
            if (!guard.add(cursor)) {
                return List.of();
            }
            RoadSegment edge = parentEdge.get(cursor);
            if (edge == null) {
                return List.of();
            }
            path.add(edge);
            cursor = edge.getFromIntersectionId();
        }
        Collections.reverse(path);
        return path;
    }

    private RecommendedRoute buildRecommendedRoute(
            int rank,
            List<RoadSegment> segments,
            VehicleClass vehicleClass,
            String dispatchId) {

        Map<String, Intersection> allIntersections = repository.getIntersectionsInternal();
        List<String> intersectionIds = new ArrayList<>();
        List<String> roadIds = new ArrayList<>();
        List<RouteSegmentStep> steps = new ArrayList<>();
        Set<String> routeWarnings = new LinkedHashSet<>();

        double totalDistance = 0.0;
        double totalEstimatedSeconds = 0.0;
        double totalFreeFlowSeconds = 0.0;
        double densitySum = 0.0;
        int totalIncidents = 0;

        if (!segments.isEmpty()) {
            intersectionIds.add(segments.getFirst().getFromIntersectionId());
        }

        for (RoadSegment segment : segments) {
            Intersection toIntersection = allIntersections.get(segment.getToIntersectionId());
            double stepEstimated = costModelService.estimateSegmentTravelSeconds(
                    segment, toIntersection, vehicleClass, dispatchId);
            double stepFreeFlow = segment.getFreeFlowSeconds();

            List<String> stepAdvisories = buildStepAdvisories(segment, vehicleClass);
            routeWarnings.addAll(stepAdvisories);

            intersectionIds.add(segment.getToIntersectionId());
            roadIds.add(segment.getId());
            steps.add(new RouteSegmentStep(
                    segment.getId(),
                    segment.getName(),
                    segment.getFromIntersectionId(),
                    segment.getToIntersectionId(),
                    roundOneDecimal(segment.getDistanceMeters()),
                    roundOneDecimal(stepEstimated),
                    roundOneDecimal(stepFreeFlow),
                    roundThreeDecimals(segment.getTrafficDensity()),
                    segment.getWeatherCondition(),
                    segment.getActiveIncidents().size(),
                    segment.isPreempted(),
                    stepAdvisories
            ));

            totalDistance += segment.getDistanceMeters();
            totalEstimatedSeconds += stepEstimated;
            totalFreeFlowSeconds += stepFreeFlow;
            densitySum += segment.getTrafficDensity();
            totalIncidents += segment.getActiveIncidents().size();
        }

        double avgDensity = segments.isEmpty() ? 0.0 : densitySum / segments.size();
        double delaySeconds = Math.max(0.0, totalEstimatedSeconds - totalFreeFlowSeconds);
        boolean cleared = vehicleClass == VehicleClass.EMERGENCY
                || segments.stream().noneMatch(RoadSegment::isPreempted);

        return new RecommendedRoute(
                rank,
                "Route #" + rank,
                vehicleClass,
                intersectionIds,
                roadIds,
                steps,
                roundOneDecimal(totalDistance),
                roundOneDecimal(totalEstimatedSeconds),
                roundOneDecimal(totalFreeFlowSeconds),
                roundOneDecimal(delaySeconds),
                roundThreeDecimals(avgDensity),
                totalIncidents,
                cleared,
                new ArrayList<>(routeWarnings)
        );
    }

    private List<String> buildStepAdvisories(RoadSegment segment, VehicleClass vehicleClass) {
        List<String> advisories = new ArrayList<>();
        if (segment.getWeatherCondition() != WeatherCondition.CLEAR) {
            advisories.add(segment.getWeatherCondition().name() + " on " + segment.getName()
                    + " (" + segment.getWeatherCondition().getAdvisory() + ")");
        }
        if (segment.getTrafficDensity() >= 0.80) {
            advisories.add("Heavy congestion (" + Math.round(segment.getTrafficDensity() * 100)
                    + "% load) on " + segment.getName());
        }
        for (RoadIncident incident : segment.getActiveIncidents()) {
            advisories.add(incident.getType().getLabel() + " [" + incident.getSeverity() + "] on "
                    + segment.getName() + " (" + incident.getBlockedLanes() + " lane(s) blocked)");
        }
        if (segment.isPreempted() && vehicleClass != VehicleClass.EMERGENCY) {
            advisories.add("Active emergency corridor preemption on " + segment.getName() + " — yield right of way");
        }
        return advisories;
    }

    private void validateEndpointsInternal(String originId, String destinationId) {
        Map<String, Intersection> map = repository.getIntersectionsInternal();
        if (!map.containsKey(originId)) {
            throw new ResourceNotFoundException("Origin intersection not found: " + originId);
        }
        if (!map.containsKey(destinationId)) {
            throw new ResourceNotFoundException("Destination intersection not found: " + destinationId);
        }
    }

    private static double roundOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static double roundThreeDecimals(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    private record NodeCost(String intersectionId, double cost) {
    }
}
