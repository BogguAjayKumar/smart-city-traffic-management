package com.smartcity.traffic.dto;

import com.smartcity.traffic.model.EmergencyPriority;
import com.smartcity.traffic.model.EmergencyVehicleType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request to dispatch an emergency vehicle and dynamically allocate a prioritized corridor.
 */
public record EmergencyDispatchRequest(
        @NotBlank(message = "vehicleId is required")
        String vehicleId,

        @NotNull(message = "vehicleType is required")
        EmergencyVehicleType vehicleType,

        @NotNull(message = "priority is required")
        EmergencyPriority priority,

        @NotBlank(message = "originIntersectionId is required")
        String originIntersectionId,

        @NotBlank(message = "destinationIntersectionId is required")
        String destinationIntersectionId,

        String notes
) {
}
