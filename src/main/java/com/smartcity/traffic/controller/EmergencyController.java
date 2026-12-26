package com.smartcity.traffic.controller;

import com.smartcity.traffic.dto.EmergencyDispatchRequest;
import com.smartcity.traffic.model.EmergencyDispatch;
import com.smartcity.traffic.service.EmergencyPriorityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for submitting emergency vehicle requests and managing green-wave corridor preemption.
 */
@RestController
@RequestMapping("/api/v1/emergencies")
public class EmergencyController {

    private final EmergencyPriorityService emergencyPriorityService;

    public EmergencyController(EmergencyPriorityService emergencyPriorityService) {
        this.emergencyPriorityService = emergencyPriorityService;
    }

    @GetMapping
    public List<EmergencyDispatch> listDispatches() {
        return emergencyPriorityService.listDispatches();
    }

    @PostMapping("/dispatch")
    @ResponseStatus(HttpStatus.CREATED)
    public EmergencyDispatch dispatchEmergency(@Valid @RequestBody EmergencyDispatchRequest request) {
        return emergencyPriorityService.dispatchEmergencyVehicle(request);
    }

    @PostMapping("/{dispatchId}/complete")
    public EmergencyDispatch completeDispatch(@PathVariable String dispatchId) {
        return emergencyPriorityService.completeDispatch(dispatchId);
    }

    @PostMapping("/{dispatchId}/cancel")
    public EmergencyDispatch cancelDispatch(@PathVariable String dispatchId) {
        return emergencyPriorityService.cancelDispatch(dispatchId);
    }
}
