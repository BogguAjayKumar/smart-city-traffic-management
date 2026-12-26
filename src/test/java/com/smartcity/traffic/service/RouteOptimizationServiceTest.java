package com.smartcity.traffic.service;

import com.smartcity.traffic.config.TrafficProperties;
import com.smartcity.traffic.dto.IncidentRequest;
import com.smartcity.traffic.dto.RouteRecommendationResponse;
import com.smartcity.traffic.dto.RouteRequest;
import com.smartcity.traffic.dto.WeatherUpdateRequest;
import com.smartcity.traffic.exception.NoRouteAvailableException;
import com.smartcity.traffic.model.IncidentSeverity;
import com.smartcity.traffic.model.IncidentType;
import com.smartcity.traffic.model.RecommendedRoute;
import com.smartcity.traffic.model.RoadSegment;
import com.smartcity.traffic.model.VehicleClass;
import com.smartcity.traffic.model.WeatherCondition;
import com.smartcity.traffic.repository.CityNetworkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteOptimizationServiceTest {

    private CityNetworkRepository repository;
    private RouteOptimizationService routeService;
    private IncidentAndWeatherService conditionsService;

    @BeforeEach
    void setUp() {
        repository = new CityNetworkRepository();
        CostModelService costModelService = new CostModelService(new TrafficProperties());
        routeService = new RouteOptimizationService(repository, costModelService);
        EmergencyPriorityService emergencyService = new EmergencyPriorityService(
                repository, routeService, costModelService);
        conditionsService = new IncidentAndWeatherService(repository, emergencyService);
    }

    @Test
    void recommendsRankedDiverseRoutesAndDetoursAroundClosedRoad() {
        RouteRecommendationResponse initial = routeService.recommendRoutes(
                new RouteRequest("HYD-CHM", "HYD-PNJ", VehicleClass.CIVILIAN, 3, false));

        assertFalse(initial.routes().isEmpty());
        RecommendedRoute best = initial.routes().getFirst();
        assertEquals("HYD-CHM", best.intersectionIds().getFirst());
        assertEquals("HYD-PNJ", best.intersectionIds().getLast());

        // Close the primary direct road segment used by the best route
        String firstRoadId = best.roadIds().getFirst();
        conditionsService.reportIncident(new IncidentRequest(
                firstRoadId, IncidentType.ACCIDENT, IncidentSeverity.CRITICAL,
                3, true, "Full closure test", 10));

        RouteRecommendationResponse detoured = routeService.recommendRoutes(
                new RouteRequest("HYD-CHM", "HYD-PNJ", VehicleClass.CIVILIAN, 2, false));

        assertFalse(detoured.routes().isEmpty());
        assertFalse(detoured.routes().getFirst().roadIds().contains(firstRoadId),
                "Detoured route must avoid the closed road segment");
    }

    @Test
    void weatherAdvisoriesAppearOnAffectedRouteSteps() {
        conditionsService.updateWeather(new WeatherUpdateRequest(null, null, WeatherCondition.STORM));

        RouteRecommendationResponse res = routeService.recommendRoutes(
                new RouteRequest("HYD-CHM", "HYD-HTC", VehicleClass.PUBLIC_TRANSIT, 2, false));

        RecommendedRoute primary = res.routes().getFirst();
        assertTrue(primary.warnings().stream().anyMatch(w -> w.contains("STORM")),
                "Storm advisory should appear in route warnings");
    }

    @Test
    void throwsNoRouteAvailableWhenOriginIsIsolated() {
        List<RoadSegment> outgoingFromChm = repository.read(
                () -> repository.getOutgoingRoadsInternal("HYD-CHM").stream().map(RoadSegment::copy).toList());

        for (RoadSegment seg : outgoingFromChm) {
            conditionsService.reportIncident(new IncidentRequest(
                    seg.getId(), IncidentType.FLOODING, IncidentSeverity.CRITICAL,
                    seg.getLanes(), true, "Isolated", 8));
        }

        assertThrows(NoRouteAvailableException.class, () ->
                routeService.recommendRoutes(new RouteRequest("HYD-CHM", "HYD-SHM", VehicleClass.CIVILIAN, 2, false)));
    }
}
