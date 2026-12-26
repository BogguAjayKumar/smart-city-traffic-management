package com.smartcity.traffic.service;

import com.smartcity.traffic.dto.DensityUpdateRequest;
import com.smartcity.traffic.dto.IncidentRequest;
import com.smartcity.traffic.dto.WeatherUpdateRequest;
import com.smartcity.traffic.exception.ResourceNotFoundException;
import com.smartcity.traffic.model.EventType;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.RoadIncident;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.WeatherCondition;
import com.smartcity.traffic.repository.CityNetworkRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Coordinates simulated traffic density updates, road incident lifecycle, and weather conditions,
 * triggering immediate emergency corridor re-evaluation whenever conditions change.
 */
@Service
public class IncidentAndWeatherService {

    private final CityNetworkRepository repository;
    private final EmergencyPriorityService emergencyPriorityService;

    public IncidentAndWeatherService(
            CityNetworkRepository repository,
            EmergencyPriorityService emergencyPriorityService) {
        this.repository = repository;
        this.emergencyPriorityService = emergencyPriorityService;
    }

    /**
     * Updates simulated traffic density for a single road segment or all roads touching a city zone.
     */
    public List<RoadSegment> updateTrafficDensity(DensityUpdateRequest request) {
        return repository.write(() -> {
            if ((request.roadId() == null || request.roadId().isBlank())
                    && (request.zone() == null || request.zone().isBlank())) {
                throw new IllegalArgumentException("Either roadId or zone must be provided");
            }

            List<RoadSegment> updated;
            if (request.roadId() != null && !request.roadId().isBlank()) {
                RoadSegment road = repository.getRoadSegmentsInternal().get(request.roadId());
                if (road == null) {
                    throw new ResourceNotFoundException("Road segment not found: " + request.roadId());
                }
                road.setTrafficDensity(request.trafficDensity());
                updated = List.of(road.copy());
                repository.recordEvent(EventType.DENSITY_UPDATED, road.getId(),
                        String.format("Updated traffic density on %s (%s) to %.0f%%",
                                road.getName(), road.getId(), road.getTrafficDensity() * 100));
            } else {
                String zone = request.zone().trim().toUpperCase();
                Map<String, Intersection> intersections = repository.getIntersectionsInternal();
                updated = repository.getRoadSegmentsInternal().values().stream()
                        .filter(road -> zoneMatches(road, intersections, zone))
                        .peek(road -> road.setTrafficDensity(request.trafficDensity()))
                        .map(RoadSegment::copy)
                        .toList();
                if (updated.isEmpty()) {
                    throw new ResourceNotFoundException("No road segments found for zone: " + request.zone());
                }
                repository.recordEvent(EventType.DENSITY_UPDATED, zone,
                        String.format("Updated traffic density across %d roads in zone %s to %.0f%%",
                                updated.size(), zone, request.trafficDensity() * 100));
            }

            emergencyPriorityService.reevaluateActiveDispatchesInternal();
            return updated;
        });
    }

    public List<RoadIncident> listActiveIncidents() {
        return repository.read(() -> repository.getActiveIncidentsInternal().values().stream()
                .map(RoadIncident::copy)
                .sorted(Comparator.comparing(RoadIncident::getReportedAt).reversed())
                .toList());
    }

    /**
     * Reports a new incident on a road segment and immediately reroutes affected emergency corridors.
     */
    public RoadIncident reportIncident(IncidentRequest request) {
        return repository.write(() -> {
            RoadSegment road = repository.getRoadSegmentsInternal().get(request.roadId());
            if (road == null) {
                throw new ResourceNotFoundException("Road segment not found: " + request.roadId());
            }

            int blockedLanes = Math.min(road.getLanes(), request.resolvedBlockedLanes());
            boolean fullClosure = request.resolvedFullClosure() || blockedLanes >= road.getLanes();
            String incidentId = String.format("INC-%03d", repository.nextIncidentNumber());
            String description = (request.description() == null || request.description().isBlank())
                    ? request.type().getLabel() + " on " + road.getName()
                    : request.description().trim();

            RoadIncident incident = new RoadIncident(
                    incidentId,
                    road.getId(),
                    request.type(),
                    request.severity(),
                    blockedLanes,
                    fullClosure,
                    description,
                    Instant.now(),
                    request.resolvedDurationTicks()
            );

            road.getActiveIncidents().add(incident);
            repository.getActiveIncidentsInternal().put(incidentId, incident);

            // Incident queue buildup raises density on the affected road
            road.setTrafficDensity(Math.min(1.5, road.getTrafficDensity() + (fullClosure ? 0.45 : 0.22)));

            repository.recordEvent(
                    EventType.INCIDENT_REPORTED,
                    incidentId,
                    String.format("%s [%s] reported on %s (%s) — %s",
                            incident.getType().getLabel(),
                            incident.getSeverity(),
                            road.getName(),
                            road.getId(),
                            fullClosure ? "FULL CLOSURE" : blockedLanes + " lane(s) blocked")
            );

            emergencyPriorityService.reevaluateActiveDispatchesInternal();
            return incident.copy();
        });
    }

    /**
     * Clears an active road incident and triggers emergency corridor re-evaluation.
     */
    public void clearIncident(String incidentId) {
        repository.writeVoid(() -> {
            RoadIncident removed = repository.getActiveIncidentsInternal().remove(incidentId);
            if (removed == null) {
                throw new ResourceNotFoundException("Road incident not found: " + incidentId);
            }
            RoadSegment road = repository.getRoadSegmentsInternal().get(removed.getRoadId());
            if (road != null) {
                road.getActiveIncidents().removeIf(i -> i.getId().equals(incidentId));
            }
            repository.recordEvent(
                    EventType.INCIDENT_CLEARED,
                    incidentId,
                    "Cleared incident " + incidentId + " on road " + removed.getRoadId()
            );
            emergencyPriorityService.reevaluateActiveDispatchesInternal();
        });
    }

    /**
     * Applies weather conditions to a specific road segment, zone, or the entire city.
     */
    public List<RoadSegment> updateWeather(WeatherUpdateRequest request) {
        return repository.write(() -> {
            WeatherCondition condition = request.weatherCondition();
            List<RoadSegment> affected;

            if (request.roadId() != null && !request.roadId().isBlank()) {
                RoadSegment road = repository.getRoadSegmentsInternal().get(request.roadId());
                if (road == null) {
                    throw new ResourceNotFoundException("Road segment not found: " + request.roadId());
                }
                road.setWeatherCondition(condition);
                affected = List.of(road.copy());
                repository.recordEvent(EventType.WEATHER_UPDATED, road.getId(),
                        "Weather set to " + condition + " on " + road.getName());
            } else if (request.zone() != null && !request.zone().isBlank()) {
                String zone = request.zone().trim().toUpperCase();
                Map<String, Intersection> intersections = repository.getIntersectionsInternal();
                affected = repository.getRoadSegmentsInternal().values().stream()
                        .filter(road -> zoneMatches(road, intersections, zone))
                        .peek(road -> road.setWeatherCondition(condition))
                        .map(RoadSegment::copy)
                        .toList();
                if (affected.isEmpty()) {
                    throw new ResourceNotFoundException("No road segments found for zone: " + request.zone());
                }
                repository.recordEvent(EventType.WEATHER_UPDATED, zone,
                        "Weather set to " + condition + " across " + affected.size() + " roads in zone " + zone);
            } else {
                affected = repository.getRoadSegmentsInternal().values().stream()
                        .peek(road -> road.setWeatherCondition(condition))
                        .map(RoadSegment::copy)
                        .toList();
                repository.recordEvent(EventType.WEATHER_UPDATED, "CITY",
                        "City-wide weather updated to " + condition + " (" + condition.getAdvisory() + ")");
            }

            emergencyPriorityService.reevaluateActiveDispatchesInternal();
            return affected;
        });
    }

    private boolean zoneMatches(RoadSegment road, Map<String, Intersection> intersections, String zone) {
        Intersection from = intersections.get(road.getFromIntersectionId());
        Intersection to = intersections.get(road.getToIntersectionId());
        return (from != null && zone.equalsIgnoreCase(from.getZone()))
                || (to != null && zone.equalsIgnoreCase(to.getZone()));
    }
}
