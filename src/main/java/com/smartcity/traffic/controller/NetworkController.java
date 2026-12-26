package com.smartcity.traffic.controller;

import com.smartcity.traffic.model.CityNetworkSnapshot;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.TrafficEvent;
import com.smartcity.traffic.repository.CityNetworkRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Exposes read-only endpoints for inspecting live city traffic telemetry, intersections, signals, and audit events.
 */
@RestController
@RequestMapping("/api/v1")
public class NetworkController {

    private final CityNetworkRepository repository;

    public NetworkController(CityNetworkRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/network")
    public CityNetworkSnapshot getNetworkSnapshot() {
        return repository.captureSnapshot();
    }

    @GetMapping("/roads")
    public List<RoadSegment> getRoads() {
        return repository.captureSnapshot().roadSegments();
    }

    @GetMapping("/signals")
    public List<Intersection> getSignals() {
        return repository.captureSnapshot().intersections();
    }

    @GetMapping("/events")
    public List<TrafficEvent> getRecentEvents(@RequestParam(defaultValue = "25") int limit) {
        int clamped = Math.max(1, Math.min(120, limit));
        List<TrafficEvent> events = repository.captureSnapshot().recentEvents();
        return events.subList(0, Math.min(clamped, events.size()));
    }
}
