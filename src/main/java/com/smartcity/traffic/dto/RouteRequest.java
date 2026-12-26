package com.smartcity.traffic.dto;

import com.smartcity.traffic.model.VehicleClass;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload for computing optimal and alternative routes between intersections.
 */
public record RouteRequest(
        @NotBlank(message = "originIntersectionId is required")
        String originIntersectionId,

        @NotBlank(message = "destinationIntersectionId is required")
        String destinationIntersectionId,

        @NotNull(message = "vehicleClass is required")
        VehicleClass vehicleClass,

        @Min(value = 1, message = "maxAlternatives must be between 1 and 8")
        @Max(value = 8, message = "maxAlternatives must be between 1 and 8")
        Integer maxAlternatives,

        Boolean avoidHighways
) {
    public int resolvedMaxAlternatives() {
        return maxAlternatives == null ? 4 : maxAlternatives;
    }

    public boolean resolvedAvoidHighways() {
        return Boolean.TRUE.equals(avoidHighways);
    }
}
