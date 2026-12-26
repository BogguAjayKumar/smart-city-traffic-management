package com.smartcity.traffic.controller;

import com.smartcity.traffic.dto.RouteRecommendationResponse;
import com.smartcity.traffic.dto.RouteRequest;
import com.smartcity.traffic.service.RouteOptimizationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoint for computing optimized routes under live congestion, weather, incident, and preemption constraints.
 */
@RestController
@RequestMapping("/api/v1/routes")
public class RouteController {

    private final RouteOptimizationService routeOptimizationService;

    public RouteController(RouteOptimizationService routeOptimizationService) {
        this.routeOptimizationService = routeOptimizationService;
    }

    @PostMapping("/recommend")
    public RouteRecommendationResponse recommendRoutes(@Valid @RequestBody RouteRequest request) {
        return routeOptimizationService.recommendRoutes(request);
    }
}
