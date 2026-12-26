package com.smartcity.traffic.controller;

import com.smartcity.traffic.model.CityNetworkSnapshot;
import com.smartcity.traffic.service.TrafficSimulationService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for stepping, pausing, resuming, and resetting the live traffic simulation.
 */
@RestController
@RequestMapping("/api/v1/simulation")
public class SimulationController {

    private final TrafficSimulationService simulationService;

    public SimulationController(TrafficSimulationService simulationService) {
        this.simulationService = simulationService;
    }

    @PostMapping("/tick")
    public CityNetworkSnapshot stepSimulation() {
        return simulationService.stepSimulation();
    }

    @PostMapping("/pause")
    public CityNetworkSnapshot pauseSimulation() {
        return simulationService.pauseSimulation();
    }

    @PostMapping("/resume")
    public CityNetworkSnapshot resumeSimulation() {
        return simulationService.resumeSimulation();
    }

    @PostMapping("/reset")
    public CityNetworkSnapshot resetSimulation() {
        return simulationService.resetSimulation();
    }

    @PostMapping("/distribute")
    public CityNetworkSnapshot distributeCityTraffic() {
        return simulationService.distributeCityTraffic();
    }
}
