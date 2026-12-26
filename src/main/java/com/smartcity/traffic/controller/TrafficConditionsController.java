package com.smartcity.traffic.controller;

import com.smartcity.traffic.dto.DensityUpdateRequest;
import com.smartcity.traffic.dto.IncidentRequest;
import com.smartcity.traffic.dto.WeatherUpdateRequest;
import com.smartcity.traffic.model.RoadIncident;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.service.IncidentAndWeatherService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for injecting simulated traffic density, road incidents, and weather conditions.
 */
@RestController
@RequestMapping("/api/v1")
public class TrafficConditionsController {

    private final IncidentAndWeatherService incidentAndWeatherService;

    public TrafficConditionsController(IncidentAndWeatherService incidentAndWeatherService) {
        this.incidentAndWeatherService = incidentAndWeatherService;
    }

    @PutMapping("/density")
    public List<RoadSegment> updateTrafficDensity(@Valid @RequestBody DensityUpdateRequest request) {
        return incidentAndWeatherService.updateTrafficDensity(request);
    }

    @GetMapping("/incidents")
    public List<RoadIncident> listActiveIncidents() {
        return incidentAndWeatherService.listActiveIncidents();
    }

    @PostMapping("/incidents")
    @ResponseStatus(HttpStatus.CREATED)
    public RoadIncident reportIncident(@Valid @RequestBody IncidentRequest request) {
        return incidentAndWeatherService.reportIncident(request);
    }

    @DeleteMapping("/incidents/{incidentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearIncident(@PathVariable String incidentId) {
        incidentAndWeatherService.clearIncident(incidentId);
    }

    @PutMapping("/weather")
    public List<RoadSegment> updateWeather(@Valid @RequestBody WeatherUpdateRequest request) {
        return incidentAndWeatherService.updateWeather(request);
    }
}
