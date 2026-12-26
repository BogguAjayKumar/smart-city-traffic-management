package com.smartcity.traffic.service;

import com.smartcity.traffic.config.TrafficProperties;
import com.smartcity.traffic.dto.EmergencyDispatchRequest;
import com.smartcity.traffic.dto.IncidentRequest;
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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmergencyPriorityServiceTest {

    private CityNetworkRepository repository;
    private EmergencyPriorityService emergencyService;
    private IncidentAndWeatherService conditionsService;

    @BeforeEach
    void setUp() {
        repository = new CityNetworkRepository();
        CostModelService costModelService = new CostModelService(new TrafficProperties());
        RouteOptimizationService routeService = new RouteOptimizationService(repository, costModelService);
        emergencyService = new EmergencyPriorityService(repository, routeService, costModelService);
        conditionsService = new IncidentAndWeatherService(repository, emergencyService);
    }

    @Test
    void dispatchPreemptsSignalsAndCompletionReleasesCorridor() {
        EmergencyDispatch dispatch = emergencyService.dispatchEmergencyVehicle(new EmergencyDispatchRequest(
                "108-AMB-01",
                EmergencyVehicleType.AMBULANCE,
                EmergencyPriority.CRITICAL_LIFE_THREAT,
                "HYD-CHM",
                "HYD-JBL",
                "Cardiac emergency"
        ));

        assertTrue(dispatch.isActive());
        assertTrue(dispatch.getPreemptedSignalCount() >= 1);
        assertTrue(dispatch.getTimeSavedSeconds() > 0.0);

        long greenWaveNodes = repository.captureSnapshot().intersections().stream()
                .filter(i -> i.getSignalPhase() == SignalPhase.EMERGENCY_GREEN_WAVE)
                .count();
        assertEquals(dispatch.getPreemptedSignalCount(), greenWaveNodes);

        EmergencyDispatch completed = emergencyService.completeDispatch(dispatch.getDispatchId());
        assertEquals(DispatchStatus.ARRIVED, completed.getStatus());

        long remainingPreemptions = repository.captureSnapshot().intersections().stream()
                .filter(Intersection::isPreempted)
                .count();
        assertEquals(0, remainingPreemptions);
    }

    @Test
    void higherPriorityEmergencyWinsContestedCorridorAndQueuesLowerPriority() {
        EmergencyDispatch mediumPolice = emergencyService.dispatchEmergencyVehicle(new EmergencyDispatchRequest(
                "HYD-POL-12",
                EmergencyVehicleType.POLICE,
                EmergencyPriority.MEDIUM,
                "HYD-KHB",
                "HYD-PNJ",
                "Traffic escort"
        ));

        assertEquals(DispatchStatus.PREEMPTING_CORRIDOR, mediumPolice.getStatus());

        EmergencyDispatch criticalAmbulance = emergencyService.dispatchEmergencyVehicle(new EmergencyDispatchRequest(
                "108-AMB-99",
                EmergencyVehicleType.AMBULANCE,
                EmergencyPriority.CRITICAL_LIFE_THREAT,
                "HYD-AMP",
                "HYD-PNJ",
                "Trauma transport"
        ));

        List<EmergencyDispatch> all = emergencyService.listDispatches();
        EmergencyDispatch updatedAmbulance = all.stream()
                .filter(d -> d.getDispatchId().equals(criticalAmbulance.getDispatchId()))
                .findFirst().orElseThrow();
        EmergencyDispatch updatedPolice = all.stream()
                .filter(d -> d.getDispatchId().equals(mediumPolice.getDispatchId()))
                .findFirst().orElseThrow();

        Intersection panjagutta = repository.findIntersection("HYD-PNJ").orElseThrow();
        assertEquals(criticalAmbulance.getDispatchId(), panjagutta.getPreemptedByDispatchId());
        assertEquals(DispatchStatus.PREEMPTING_CORRIDOR, updatedAmbulance.getStatus());
        assertEquals(DispatchStatus.QUEUED_FOR_PREEMPTION, updatedPolice.getStatus());
    }

    @Test
    void incidentOnActiveCorridorTriggersDynamicReroute() {
        EmergencyDispatch dispatch = emergencyService.dispatchEmergencyVehicle(new EmergencyDispatchRequest(
                "HYD-FIRE-07",
                EmergencyVehicleType.FIRE_TRUCK,
                EmergencyPriority.HIGH,
                "HYD-CHM",
                "HYD-HTC",
                "Structure fire"
        ));

        String firstRoadId = dispatch.getAssignedRoadIds().getFirst();
        List<String> originalRoads = List.copyOf(dispatch.getAssignedRoadIds());

        conditionsService.reportIncident(new IncidentRequest(
                firstRoadId, IncidentType.HAZARD, IncidentSeverity.CRITICAL,
                4, true, "Downed power line", 10));

        EmergencyDispatch rerouted = emergencyService.listDispatches().stream()
                .filter(d -> d.getDispatchId().equals(dispatch.getDispatchId()))
                .findFirst().orElseThrow();

        assertEquals(1, rerouted.getRerouteCount());
        assertNotEquals(originalRoads, rerouted.getAssignedRoadIds());
        assertFalse(rerouted.getAssignedRoadIds().contains(firstRoadId));
    }
}
