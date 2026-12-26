package com.smartcity.traffic.controller;

import com.smartcity.traffic.model.EmergencyPriority;
import com.smartcity.traffic.model.EmergencyVehicleType;
import com.smartcity.traffic.model.IncidentSeverity;
import com.smartcity.traffic.model.IncidentType;
import com.smartcity.traffic.model.VehicleClass;
import com.smartcity.traffic.model.WeatherCondition;
import com.smartcity.traffic.repository.CityNetworkRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the interactive Smart-City Traffic Operations Center dashboard.
 */
@Controller
public class DashboardController {

    private final CityNetworkRepository repository;

    public DashboardController(CityNetworkRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/")
    public String dashboard(Model model) {
        model.addAttribute("snapshot", repository.captureSnapshot());
        model.addAttribute("vehicleClasses", VehicleClass.values());
        model.addAttribute("emergencyTypes", EmergencyVehicleType.values());
        model.addAttribute("emergencyPriorities", EmergencyPriority.values());
        model.addAttribute("incidentTypes", IncidentType.values());
        model.addAttribute("incidentSeverities", IncidentSeverity.values());
        model.addAttribute("weatherConditions", WeatherCondition.values());
        return "index";
    }
}
