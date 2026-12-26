package com.smartcity.traffic.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/**
 * Request to override simulated traffic density on a specific road segment or across a city zone.
 */
public record DensityUpdateRequest(
        String roadId,
        String zone,

        @NotNull(message = "trafficDensity is required")
        @DecimalMin(value = "0.0", message = "trafficDensity must be >= 0.0")
        @DecimalMax(value = "2.0", message = "trafficDensity must be <= 2.0")
        Double trafficDensity
) {
}
