package com.smartcity.traffic.repository;

import com.smartcity.traffic.model.CityKpiSummary;
import com.smartcity.traffic.model.CityNetworkSnapshot;
import com.smartcity.traffic.model.EmergencyDispatch;
import com.smartcity.traffic.model.EventType;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.RoadIncident;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.RoadType;
import com.smartcity.traffic.model.SignalPhase;
import com.smartcity.traffic.model.TrafficEvent;
import com.smartcity.traffic.model.WeatherCondition;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

/**
 * Thread-safe in-memory repository holding the live smart-city road graph, incidents,
 * emergency dispatches, and decision audit log.
 */
@Repository
public class CityNetworkRepository {

    private static final int MAX_EVENT_HISTORY = 120;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Map<String, Intersection> intersections = new LinkedHashMap<>();
    private final Map<String, RoadSegment> roadSegments = new LinkedHashMap<>();
    private final Map<String, List<String>> outgoingRoadIds = new LinkedHashMap<>();
    private final Map<String, RoadIncident> activeIncidents = new LinkedHashMap<>();
    private final Map<String, EmergencyDispatch> dispatches = new LinkedHashMap<>();
    private final Deque<TrafficEvent> eventHistory = new ArrayDeque<>();

    private final AtomicLong simulationTick = new AtomicLong(0);
    private final AtomicLong eventSequence = new AtomicLong(0);
    private final AtomicLong incidentSequence = new AtomicLong(0);
    private final AtomicLong dispatchSequence = new AtomicLong(0);
    private final AtomicBoolean autoSimulationRunning = new AtomicBoolean(true);

    public CityNetworkRepository() {
        seedDefaultCityTopology();
    }

    public <T> T read(Supplier<T> action) {
        lock.readLock().lock();
        try {
            return action.get();
        } finally {
            lock.readLock().unlock();
        }
    }

    public <T> T write(Supplier<T> action) {
        lock.writeLock().lock();
        try {
            return action.get();
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void writeVoid(Runnable action) {
        lock.writeLock().lock();
        try {
            action.run();
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void resetToDefault() {
        writeVoid(() -> {
            intersections.clear();
            roadSegments.clear();
            outgoingRoadIds.clear();
            activeIncidents.clear();
            dispatches.clear();
            eventHistory.clear();
            simulationTick.set(0);
            eventSequence.set(0);
            incidentSequence.set(0);
            dispatchSequence.set(0);
            seedDefaultCityTopology();
            recordEvent(EventType.SIMULATION_TICK, "CITY", "City network reset to initial baseline topology");
        });
    }

    public Map<String, Intersection> getIntersectionsInternal() {
        return intersections;
    }

    public Map<String, RoadSegment> getRoadSegmentsInternal() {
        return roadSegments;
    }

    public Map<String, RoadIncident> getActiveIncidentsInternal() {
        return activeIncidents;
    }

    public Map<String, EmergencyDispatch> getDispatchesInternal() {
        return dispatches;
    }

    public List<RoadSegment> getOutgoingRoadsInternal(String intersectionId) {
        List<String> ids = outgoingRoadIds.getOrDefault(intersectionId, List.of());
        List<RoadSegment> result = new ArrayList<>(ids.size());
        for (String id : ids) {
            RoadSegment segment = roadSegments.get(id);
            if (segment != null) {
                result.add(segment);
            }
        }
        return result;
    }

    public Optional<Intersection> findIntersection(String intersectionId) {
        return read(() -> Optional.ofNullable(intersections.get(intersectionId)).map(Intersection::copy));
    }

    public Optional<RoadSegment> findRoadSegment(String roadId) {
        return read(() -> Optional.ofNullable(roadSegments.get(roadId)).map(RoadSegment::copy));
    }

    public long nextIncidentNumber() {
        return incidentSequence.incrementAndGet();
    }

    public long nextDispatchNumber() {
        return dispatchSequence.incrementAndGet();
    }

    public long incrementSimulationTick() {
        return simulationTick.incrementAndGet();
    }

    public long getSimulationTick() {
        return simulationTick.get();
    }

    public boolean isAutoSimulationRunning() {
        return autoSimulationRunning.get();
    }

    public void setAutoSimulationRunning(boolean running) {
        autoSimulationRunning.set(running);
    }

    public void markRoadsUtilizedInternal(Collection<String> roadIds) {
        if (roadIds == null) {
            return;
        }
        for (String roadId : roadIds) {
            RoadSegment segment = roadSegments.get(roadId);
            if (segment != null && !segment.isFullyClosed()) {
                segment.setUtilized(true);
            }
        }
    }

    public void recordEvent(EventType type, String subjectId, String message) {
        long seq = eventSequence.incrementAndGet();
        eventHistory.addFirst(new TrafficEvent(seq, Instant.now(), type, subjectId, message));
        while (eventHistory.size() > MAX_EVENT_HISTORY) {
            eventHistory.removeLast();
        }
    }

    public CityNetworkSnapshot captureSnapshot() {
        return read(() -> {
            List<Intersection> intersectionCopies = intersections.values().stream()
                    .map(Intersection::copy)
                    .toList();
            List<RoadSegment> roadCopies = roadSegments.values().stream()
                    .map(RoadSegment::copy)
                    .toList();
            List<RoadIncident> incidentCopies = activeIncidents.values().stream()
                    .map(RoadIncident::copy)
                    .sorted(Comparator.comparing(RoadIncident::getReportedAt).reversed())
                    .toList();
            List<EmergencyDispatch> dispatchCopies = dispatches.values().stream()
                    .map(EmergencyDispatch::copy)
                    .sorted(Comparator.comparing(EmergencyDispatch::isActive).reversed()
                            .thenComparing(EmergencyDispatch::getRequestedAt).reversed())
                    .toList();
            List<TrafficEvent> events = new ArrayList<>(eventHistory);

            double avgDensity = roadCopies.stream()
                    .mapToDouble(RoadSegment::getTrafficDensity)
                    .average()
                    .orElse(0.0);
            int congestedCount = (int) roadCopies.stream()
                    .filter(r -> r.getTrafficDensity() >= 0.75)
                    .count();
            int closedCount = (int) roadCopies.stream()
                    .filter(RoadSegment::isFullyClosed)
                    .count();
            int activeEmergencyCount = (int) dispatchCopies.stream()
                    .filter(EmergencyDispatch::isActive)
                    .count();
            int preemptedSignals = (int) intersectionCopies.stream()
                    .filter(Intersection::isPreempted)
                    .count();
            int utilizedCount = (int) roadCopies.stream()
                    .filter(r -> !r.isFullyClosed() && r.isUtilized())
                    .count();
            int openRoadCount = Math.max(1, roadCopies.size() - closedCount);
            double utilizationPct = Math.round((utilizedCount * 1000.0) / openRoadCount) / 10.0;
            WeatherCondition dominantWeather = determineDominantWeather(roadCopies);

            CityKpiSummary kpis = new CityKpiSummary(
                    simulationTick.get(),
                    autoSimulationRunning.get(),
                    intersectionCopies.size(),
                    roadCopies.size(),
                    Math.round(avgDensity * 1000.0) / 1000.0,
                    congestedCount,
                    closedCount,
                    incidentCopies.size(),
                    activeEmergencyCount,
                    preemptedSignals,
                    utilizedCount,
                    utilizationPct,
                    dominantWeather
            );

            return new CityNetworkSnapshot(
                    Instant.now(),
                    kpis,
                    Collections.unmodifiableList(intersectionCopies),
                    Collections.unmodifiableList(roadCopies),
                    Collections.unmodifiableList(incidentCopies),
                    Collections.unmodifiableList(dispatchCopies),
                    Collections.unmodifiableList(events)
            );
        });
    }

    private WeatherCondition determineDominantWeather(List<RoadSegment> roads) {
        Map<WeatherCondition, Integer> counts = new LinkedHashMap<>();
        for (RoadSegment road : roads) {
            counts.merge(road.getWeatherCondition(), 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .max(Map.Entry.<WeatherCondition, Integer>comparingByValue()
                        .thenComparing(e -> e.getKey().getTravelTimeMultiplier()))
                .map(Map.Entry::getKey)
                .orElse(WeatherCondition.CLEAR);
    }

    private void seedDefaultCityTopology() {
        HyderabadTopologySeed seed = loadHyderabadTopologySeed();
        double minLat = seed.intersections().stream().mapToDouble(SeedIntersection::lat).min().orElse(17.24);
        double maxLat = seed.intersections().stream().mapToDouble(SeedIntersection::lat).max().orElse(17.54);
        double minLng = seed.intersections().stream().mapToDouble(SeedIntersection::lng).min().orElse(78.26);
        double maxLng = seed.intersections().stream().mapToDouble(SeedIntersection::lng).max().orElse(78.57);

        for (SeedIntersection node : seed.intersections()) {
            int x = (int) Math.round(70 + ((node.lng() - minLng) / Math.max(0.01, maxLng - minLng)) * 800);
            int y = (int) Math.round(470 - ((node.lat() - minLat) / Math.max(0.01, maxLat - minLat)) * 410);
            addIntersection(node.id(), node.name(), node.zone(), x, y, node.lat(), node.lng());
        }

        for (SeedRoad road : seed.roads()) {
            List<double[]> forwardPath = road.path() == null ? List.of() : road.path();
            List<double[]> reversePath = new ArrayList<>(forwardPath);
            Collections.reverse(reversePath);

            addBidirectionalRoad(
                    road.id(),
                    road.name(),
                    road.from(),
                    road.to(),
                    road.distanceMeters(),
                    road.speedKmh(),
                    road.lanes(),
                    road.capacity(),
                    RoadType.valueOf(road.roadType()),
                    road.forwardDensity(),
                    road.reverseDensity(),
                    forwardPath,
                    reversePath
            );
        }

        // Mark initial adaptive signal relief on high-load IT corridor & central hubs
        for (String hubId : List.of("HYD-PNJ", "HYD-AMP", "HYD-MDP", "HYD-HTC")) {
            Intersection hub = intersections.get(hubId);
            if (hub != null) {
                hub.setSignalPhase(SignalPhase.ADAPTIVE_CONGESTION_RELIEF);
            }
        }

        recordEvent(
                EventType.SIMULATION_TICK,
                "HYDERABAD",
                "Initialized Hyderabad Metro road network with " + intersections.size()
                        + " intersections and " + roadSegments.size() + " directional segments"
        );
    }

    private HyderabadTopologySeed loadHyderabadTopologySeed() {
        ClassPathResource resource = new ClassPathResource("hyderabad-network.json");
        try (InputStream in = resource.getInputStream()) {
            ObjectMapper mapper = new ObjectMapper();
            return mapper.readValue(in, HyderabadTopologySeed.class);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load hyderabad-network.json", ex);
        }
    }

    private void addIntersection(String id, String name, String zone, int x, int y, double lat, double lng) {
        intersections.put(id, new Intersection(id, name, zone, x, y, lat, lng));
        outgoingRoadIds.put(id, new ArrayList<>());
    }

    private void addBidirectionalRoad(
            String baseId,
            String name,
            String fromId,
            String toId,
            double distanceMeters,
            double baseSpeedKmh,
            int lanes,
            int capacity,
            RoadType roadType,
            double forwardDensity,
            double reverseDensity,
            List<double[]> forwardPath,
            List<double[]> reversePath) {
        String fwdId = baseId + "-F";
        RoadSegment forward = new RoadSegment(
                fwdId, name + " (Fwd)", fromId, toId, distanceMeters, baseSpeedKmh, lanes, capacity,
                roadType, forwardDensity, forwardPath
        );
        roadSegments.put(fwdId, forward);
        outgoingRoadIds.get(fromId).add(fwdId);

        String revId = baseId + "-R";
        RoadSegment reverse = new RoadSegment(
                revId, name + " (Rev)", toId, fromId, distanceMeters, baseSpeedKmh, lanes, capacity,
                roadType, reverseDensity, reversePath
        );
        roadSegments.put(revId, reverse);
        outgoingRoadIds.get(toId).add(revId);
    }

    private record HyderabadTopologySeed(
            String city,
            double centerLat,
            double centerLng,
            List<SeedIntersection> intersections,
            List<SeedRoad> roads
    ) {
    }

    private record SeedIntersection(
            String id,
            String name,
            String zone,
            double lat,
            double lng
    ) {
    }

    private record SeedRoad(
            String id,
            String name,
            String from,
            String to,
            double distanceMeters,
            double speedKmh,
            int lanes,
            int capacity,
            String roadType,
            double forwardDensity,
            double reverseDensity,
            List<double[]> path
    ) {
    }
}
