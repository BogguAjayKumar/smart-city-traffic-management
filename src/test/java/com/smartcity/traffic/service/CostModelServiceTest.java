package com.smartcity.traffic.service;

import com.smartcity.traffic.config.TrafficProperties;
import com.smartcity.traffic.model.IncidentSeverity;
import com.smartcity.traffic.model.IncidentType;
import com.smartcity.traffic.model.Intersection;
import com.smartcity.traffic.model.RoadIncident;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.RoadType;
import com.smartcity.traffic.model.SignalPhase;
import com.smartcity.traffic.model.VehicleClass;
import com.smartcity.traffic.model.WeatherCondition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CostModelServiceTest {

    private CostModelService costModelService;

    @BeforeEach
    void setUp() {
        costModelService = new CostModelService(new TrafficProperties());
    }

    @Test
    void weatherAndCongestionIncreaseTravelTime() {
        RoadSegment clearRoad = new RoadSegment(
                "R1", "Test Arterial", "A", "B", 1800, 60, 3, 2400, RoadType.ARTERIAL, 0.25);
        Intersection dest = new Intersection("B", "Dest", "DOWNTOWN", 100, 100);

        double baseline = costModelService.estimateSegmentTravelSeconds(clearRoad, dest, VehicleClass.CIVILIAN, null);

        clearRoad.setTrafficDensity(1.10);
        clearRoad.setWeatherCondition(WeatherCondition.ICE);
        double severe = costModelService.estimateSegmentTravelSeconds(clearRoad, dest, VehicleClass.CIVILIAN, null);

        assertTrue(severe > baseline * 1.8, "Expected severe congestion + ice to significantly increase ETA");
    }

    @Test
    void emergencyVehicleReceivesSignalPreemptionAndCivilianAvoidsCorridor() {
        RoadSegment corridor = new RoadSegment(
                "R-EMG", "Emergency Spine", "A", "B", 1800, 60, 3, 2400, RoadType.ARTERIAL, 0.80);
        corridor.setPreemptedByDispatchId("EMG-001");

        Intersection dest = new Intersection("B", "Dest", "DOWNTOWN", 100, 100);
        dest.setSignalPhase(SignalPhase.EMERGENCY_GREEN_WAVE);
        dest.setPreemptedByDispatchId("EMG-001");
        dest.setGreenCorridorRoadId("R-EMG");

        double emergencyEta = costModelService.estimateSegmentTravelSeconds(
                corridor, dest, VehicleClass.EMERGENCY, "EMG-001");
        double civilianEta = costModelService.estimateSegmentTravelSeconds(
                corridor, dest, VehicleClass.CIVILIAN, null);
        double civilianWeight = costModelService.computeRoutingWeight(
                corridor, dest, VehicleClass.CIVILIAN, null, false);

        assertTrue(emergencyEta < civilianEta, "Emergency ETA should be faster under green-wave preemption");
        assertTrue(civilianWeight > civilianEta, "Civilian routing weight should include corridor avoidance penalty");
    }

    @Test
    void closedRoadIsImpassableAndAvoidHighwaysRespectsVehicleClass() {
        RoadSegment highway = new RoadSegment(
                "R-HWY", "Expressway", "A", "B", 2000, 90, 4, 4000, RoadType.HIGHWAY, 0.30);

        assertFalse(costModelService.isTraversable(highway, VehicleClass.CIVILIAN, true));
        assertTrue(costModelService.isTraversable(highway, VehicleClass.EMERGENCY, true));

        highway.getActiveIncidents().add(new RoadIncident(
                "INC-1", "R-HWY", IncidentType.ACCIDENT, IncidentSeverity.CRITICAL,
                4, true, "Pileup", Instant.now(), 10));

        assertFalse(costModelService.isTraversable(highway, VehicleClass.EMERGENCY, false));
        assertEquals(Double.POSITIVE_INFINITY,
                costModelService.computeRoutingWeight(highway, null, VehicleClass.EMERGENCY, "EMG-1", false));
    }
}
