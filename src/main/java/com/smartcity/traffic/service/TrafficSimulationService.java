package com.smartcity.traffic.service;

import com.smartcity.traffic.config.TrafficProperties;
import com.smartcity.traffic.model.CityNetworkSnapshot;
import com.smartcity.traffic.model.EventType;
import com.smartcity.traffic.model.IncidentType;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.RecommendedRoute;
import com.smartcity.traffic.model.RoadIncident;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.SignalPhase;
import com.smartcity.traffic.model.VehicleClass;
import com.smartcity.traffic.repository.CityNetworkRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Drives periodic and manual simulation ticks: evolves simulated traffic density, expires
 * timed incidents, adapts non-preempted intersection signal timing, and advances emergency vehicles.
 */
@Service
public class TrafficSimulationService {

    private final CityNetworkRepository repository;
    private final EmergencyPriorityService emergencyPriorityService;
    private final RouteOptimizationService routeOptimizationService;
    private final TrafficProperties properties;
    private final Random random = new Random(42L);

    public TrafficSimulationService(
            CityNetworkRepository repository,
            EmergencyPriorityService emergencyPriorityService,
            RouteOptimizationService routeOptimizationService,
            TrafficProperties properties) {
        this.repository = repository;
        this.emergencyPriorityService = emergencyPriorityService;
        this.routeOptimizationService = routeOptimizationService;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initializeCityWideUtilization() {
        if (properties.isAutoTickEnabled()) {
            distributeCityTraffic();
        }
    }

    @Scheduled(fixedDelayString = "${smartcity.simulation.tick-interval-ms:5000}")
    public void scheduledTick() {
        if (properties.isAutoTickEnabled() && repository.isAutoSimulationRunning()) {
            stepSimulation();
        }
    }

    /**
     * Advances the simulation by one discrete tick and returns the updated network snapshot.
     */
    public CityNetworkSnapshot stepSimulation() {
        repository.writeVoid(() -> {
            long tick = repository.incrementSimulationTick();
            boolean incidentStateChanged = expireTimedIncidentsInternal();
            evolveTrafficDensitiesInternal(tick);
            routeRotatingCityTripsInternal(tick);
            adaptCongestionSignalsInternal();
            emergencyPriorityService.advanceActiveDispatchesOneTickInternal();
            if (incidentStateChanged) {
                emergencyPriorityService.reevaluateActiveDispatchesInternal();
            }
        });
        return repository.captureSnapshot();
    }

    public CityNetworkSnapshot pauseSimulation() {
        repository.setAutoSimulationRunning(false);
        repository.writeVoid(() -> repository.recordEvent(
                EventType.SIMULATION_TICK, "SIMULATOR", "Auto-simulation paused by operator"));
        return repository.captureSnapshot();
    }

    public CityNetworkSnapshot resumeSimulation() {
        repository.setAutoSimulationRunning(true);
        repository.writeVoid(() -> repository.recordEvent(
                EventType.SIMULATION_TICK, "SIMULATOR", "Auto-simulation resumed by operator"));
        return repository.captureSnapshot();
    }

    public CityNetworkSnapshot resetSimulation() {
        repository.resetToDefault();
        return repository.captureSnapshot();
    }

    /**
     * Distributes simulated multi-class fleet demand across diverse corridors spanning
     * all city zones so every traversable road segment in the city is actively utilized.
     */
    public CityNetworkSnapshot distributeCityTraffic() {
        repository.writeVoid(() -> {
            List<String[]> cityCorridorPairs = List.of(
                    new String[]{"HYD-CHM", "HYD-HTC"},
                    new String[]{"HYD-SEC", "HYD-GCH"},
                    new String[]{"HYD-MRD", "HYD-SHM"},
                    new String[]{"HYD-PAT", "HYD-GHK"},
                    new String[]{"HYD-ECIL", "HYD-FND"},
                    new String[]{"HYD-LBN", "HYD-MYP"},
                    new String[]{"HYD-ALW", "HYD-RJN"},
                    new String[]{"HYD-UPP", "HYD-KKP"},
                    new String[]{"HYD-TKG", "HYD-BCH"},
                    new String[]{"HYD-PED", "HYD-LNG"},
                    new String[]{"HYD-SHP", "HYD-TSG"},
                    new String[]{"HYD-FLK", "HYD-KPH"},
                    new String[]{"HYD-SNT", "HYD-TOL"},
                    new String[]{"HYD-AMB", "HYD-BJH"},
                    new String[]{"HYD-DLS", "HYD-KND"},
                    new String[]{"HYD-MDH", "HYD-NCL"}
            );

            // 1. Bidirectional multi-class strategic routing across all metro zones
            for (String[] pair : cityCorridorPairs) {
                routePairBothWaysInternal(pair[0], pair[1], VehicleClass.CIVILIAN, 3);
                routePairBothWaysInternal(pair[0], pair[1], VehicleClass.PUBLIC_TRANSIT, 2);
            }

            // 2. Ensure every remaining open directional road segment carries active feeder/bypass flow
            for (RoadSegment segment : repository.getRoadSegmentsInternal().values()) {
                if (segment.isFullyClosed() || segment.isUtilized()) {
                    continue;
                }
                segment.setUtilized(true);
                double boosted = Math.max(0.36, Math.min(0.84, segment.getTrafficDensity() + 0.08));
                segment.setTrafficDensity(boosted);

                // Route downstream continuation so feeder traffic flows into the wider network
                List<RecommendedRoute> continuation = routeOptimizationService.findDiverseRoutesInternal(
                        segment.getToIntersectionId(), "HYD-PNJ", VehicleClass.COMMERCIAL_FREIGHT, null, false, 1);
                if (!continuation.isEmpty()) {
                    repository.markRoadsUtilizedInternal(continuation.getFirst().roadIds());
                }
            }

            long openRoads = repository.getRoadSegmentsInternal().values().stream()
                    .filter(r -> !r.isFullyClosed())
                    .count();
            long utilizedRoads = repository.getRoadSegmentsInternal().values().stream()
                    .filter(r -> !r.isFullyClosed() && r.isUtilized())
                    .count();

            adaptCongestionSignalsInternal();
            emergencyPriorityService.reevaluateActiveDispatchesInternal();
            repository.recordEvent(
                    EventType.DENSITY_UPDATED,
                    "HYDERABAD",
                    String.format("Balanced city fleet across %d / %d open Hyderabad corridors (100%% route utilization)",
                            utilizedRoads, openRoads)
            );
        });
        return repository.captureSnapshot();
    }

    private void routePairBothWaysInternal(String a, String b, VehicleClass vehicleClass, int alternatives) {
        Map<String, Intersection> intersections = repository.getIntersectionsInternal();
        if (!intersections.containsKey(a) || !intersections.containsKey(b)) {
            return;
        }
        applyRoutesToNetworkInternal(routeOptimizationService.findDiverseRoutesInternal(
                a, b, vehicleClass, null, false, alternatives));
        applyRoutesToNetworkInternal(routeOptimizationService.findDiverseRoutesInternal(
                b, a, vehicleClass, null, false, alternatives));
    }

    private void applyRoutesToNetworkInternal(List<RecommendedRoute> corridors) {
        for (int i = 0; i < corridors.size(); i++) {
            double shareBoost = switch (i) {
                case 0 -> 0.04;
                case 1 -> 0.06;
                default -> 0.08;
            };
            for (String roadId : corridors.get(i).roadIds()) {
                RoadSegment seg = repository.getRoadSegmentsInternal().get(roadId);
                if (seg != null && !seg.isFullyClosed()) {
                    seg.setUtilized(true);
                    double next = Math.min(0.90, seg.getTrafficDensity() + shareBoost * (1.0 - seg.getTrafficDensity() * 0.55));
                    seg.setTrafficDensity(next);
                }
            }
        }
    }

    private void routeRotatingCityTripsInternal(long tick) {
        List<String> keys = new ArrayList<>(repository.getIntersectionsInternal().keySet());
        if (keys.size() < 4) {
            return;
        }
        int offset = (int) (tick % keys.size());
        for (int i = 0; i < 6; i++) {
            String origin = keys.get((offset + i * 5) % keys.size());
            String dest = keys.get((offset + i * 5 + keys.size() / 2) % keys.size());
            if (!origin.equals(dest)) {
                applyRoutesToNetworkInternal(routeOptimizationService.findDiverseRoutesInternal(
                        origin, dest, VehicleClass.CIVILIAN, null, false, 2));
            }
        }
    }

    private boolean expireTimedIncidentsInternal() {
        boolean anyExpired = false;
        Iterator<Map.Entry<String, RoadIncident>> it = repository.getActiveIncidentsInternal().entrySet().iterator();
        List<RoadIncident> expired = new ArrayList<>();

        while (it.hasNext()) {
            RoadIncident incident = it.next().getValue();
            int nextTicks = incident.getRemainingTicks() - 1;
            incident.setRemainingTicks(nextTicks);
            if (nextTicks <= 0) {
                it.remove();
                expired.add(incident);
                anyExpired = true;
            }
        }

        for (RoadIncident incident : expired) {
            RoadSegment road = repository.getRoadSegmentsInternal().get(incident.getRoadId());
            if (road != null) {
                road.getActiveIncidents().removeIf(i -> i.getId().equals(incident.getId()));
                road.setTrafficDensity(Math.max(0.25, road.getTrafficDensity() - 0.18));
            }
            repository.recordEvent(
                    EventType.INCIDENT_CLEARED,
                    incident.getId(),
                    "Incident " + incident.getId() + " on " + incident.getRoadId() + " auto-cleared after resolution window"
            );
        }
        return anyExpired;
    }

    private void evolveTrafficDensitiesInternal(long tick) {
        double rushWave = 0.04 * Math.sin(tick * 0.45);
        for (RoadSegment road : repository.getRoadSegmentsInternal().values()) {
            double delta = rushWave + ((random.nextDouble() - 0.48) * 0.06);

            if (!road.getActiveIncidents().isEmpty()) {
                delta += 0.05;
            }
            if (road.isPreempted()) {
                delta -= 0.04;
            }

            double targetBaseline = road.getActiveIncidents().isEmpty() ? 0.48 : 0.90;
            delta += (targetBaseline - road.getTrafficDensity()) * 0.08;

            road.setTrafficDensity(road.getTrafficDensity() + delta);

            // Spill excess traffic onto underutilized alternate outgoing routes from the same junction
            if (road.getTrafficDensity() >= 0.72) {
                List<RoadSegment> siblings = repository.getOutgoingRoadsInternal(road.getFromIntersectionId());
                for (RoadSegment alt : siblings) {
                    if (!alt.getId().equals(road.getId()) && !alt.isFullyClosed() && alt.getTrafficDensity() < 0.52) {
                        alt.setTrafficDensity(alt.getTrafficDensity() + 0.03);
                    }
                }
            }
        }
    }

    private void adaptCongestionSignalsInternal() {
        Map<String, RoadSegment> roads = repository.getRoadSegmentsInternal();
        for (Intersection intersection : repository.getIntersectionsInternal().values()) {
            if (intersection.isPreempted()) {
                continue;
            }
            boolean hasSignalOutage = roads.values().stream()
                    .filter(r -> r.getToIntersectionId().equals(intersection.getId())
                            || r.getFromIntersectionId().equals(intersection.getId()))
                    .flatMap(r -> r.getActiveIncidents().stream())
                    .anyMatch(i -> i.getType() == IncidentType.SIGNAL_OUTAGE);

            if (hasSignalOutage) {
                intersection.setSignalPhase(SignalPhase.ALL_RED_SAFETY_HOLD);
                continue;
            }

            double incomingDensity = roads.values().stream()
                    .filter(r -> r.getToIntersectionId().equals(intersection.getId()))
                    .mapToDouble(RoadSegment::getTrafficDensity)
                    .max()
                    .orElse(0.0);

            if (incomingDensity >= 0.72) {
                intersection.setSignalPhase(SignalPhase.ADAPTIVE_CONGESTION_RELIEF);
            } else {
                intersection.setSignalPhase(SignalPhase.NORMAL_CYCLE);
            }
        }
    }
}
