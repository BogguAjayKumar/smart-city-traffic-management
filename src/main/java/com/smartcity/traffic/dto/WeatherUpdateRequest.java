package com.smartcity.traffic.dto;

import com.smartcity.traffic.model.WeatherCondition;
import jakarta.validation.constraints.NotNull;

/**
 * Request to apply weather conditions to a specific road segment, city zone, or city-wide.
 */
public record WeatherUpdateRequest(
        String zone,
        String roadId,

        @NotNull(message = "weatherCondition is required")
        WeatherCondition weatherCondition
) {
}
