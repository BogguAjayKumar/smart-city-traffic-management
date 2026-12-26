package com.smartcity.traffic.service;

import com.smartcity.traffic.config.TrafficProperties;
import com.smartcity.traffic.dto.DensityUpdateRequest;
import com.smartcity.traffic.dto.EmergencyDispatchRequest;
import com.smartcity.traffic.dto.IncidentRequest;
import com.smartcity.traffic.model.CityNetworkSnapshot;
import com.smartcity.traffic.model.DispatchStatus;
import com.smartcity.traffic.model.EmergencyDispatch;
import com.smartcity.traffic.model.EmergencyPriority;
import com.smartcity.traffic.model.EmergencyVehicleType;
import com.smartcity.traffic.model.IncidentSeverity;
import com.smartcity.traffic.model.IncidentType;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.SignalPhase;
import com.smartcity.traffic.repository.CityNetworkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrafficSimulationServiceTest {

    private CityNetworkRepository repository;
    private TrafficSimulationService simulationService;
    private EmergencyPriorityService emergencyService;
    private IncidentAndWeatherService conditionsService;

    @BeforeEach
    void setUp() {
        repository = new CityNetworkRepository();
        TrafficProperties properties = new TrafficProperties();
        CostModelService costModelService = new CostModelService(properties);
        RouteOptimizationService routeService = new RouteOptimizationService(repository, costModelService);
        emergencyService = new EmergencyPriorityService(repository, routeService, costModelService);
        conditionsService = new IncidentAndWeatherService(repository, emergencyService);
        simulationService = new TrafficSimulationService(repository, emergencyService, routeService, properties);
    }

    @Test
    void ticksExpireIncidentsAdaptSignalsAndAdvanceEmergencyToArrival() {
        conditionsService.reportIncident(new IncidentRequest(
                "R-PNJ-AMP-F", IncidentType.SIGNAL_OUTAGE, IncidentSeverity.HIGH,
                1, false, "Controller fault", 2));

        conditionsService.updateTrafficDensity(new DensityUpdateRequest("R-KHB-PAR-F", null, 0.95));

        EmergencyDispatch dispatch = emergencyService.dispatchEmergencyVehicle(new EmergencyDispatchRequest(
                "108-AMB-77",
                EmergencyVehicleType.AMBULANCE,
                EmergencyPriority.CRITICAL_LIFE_THREAT,
                "HYD-CHM",
                "HYD-KHB",
                "Urgent transfer"
        ));

        CityNetworkSnapshot tick1 = simulationService.stepSimulation();
        assertEquals(1, tick1.kpis().simulationTick());
        assertEquals(1, tick1.kpis().activeIncidentsCount());

        Intersection amp = repository.findIntersection("HYD-AMP").orElseThrow();
        assertEquals(SignalPhase.ALL_RED_SAFETY_HOLD, amp.getSignalPhase());

        // Step enough ticks for incident (2 ticks) to expire and ambulance to arrive
        CityNetworkSnapshot finalSnapshot = tick1;
        for (int i = 0; i < 6; i++) {
            finalSnapshot = simulationService.stepSimulation();
        }

        assertEquals(0, finalSnapshot.kpis().activeIncidentsCount());
        EmergencyDispatch completed = finalSnapshot.emergencyDispatches().stream()
                .filter(d -> d.getDispatchId().equals(dispatch.getDispatchId()))
                .findFirst().orElseThrow();
        assertEquals(DispatchStatus.ARRIVED, completed.getStatus());
        assertFalse(completed.isActive());
    }

    @Test
    void pauseResumeAndResetWorkCleanly() {
        CityNetworkSnapshot paused = simulationService.pauseSimulation();
        assertFalse(paused.kpis().autoSimulationRunning());

        simulationService.stepSimulation();
        CityNetworkSnapshot resumed = simulationService.resumeSimulation();
        assertTrue(resumed.kpis().autoSimulationRunning());
        assertEquals(1, resumed.kpis().simulationTick());

        CityNetworkSnapshot reset = simulationService.resetSimulation();
        assertEquals(0, reset.kpis().simulationTick());
        assertEquals(0, reset.kpis().activeIncidentsCount());
        assertEquals(0, reset.kpis().activeEmergencyDispatchesCount());
    }
}
