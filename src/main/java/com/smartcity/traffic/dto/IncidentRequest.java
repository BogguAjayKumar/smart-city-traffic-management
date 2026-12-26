package com.smartcity.traffic.dto;

import com.smartcity.traffic.model.IncidentSeverity;
import com.smartcity.traffic.model.IncidentType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request to report a road incident on a directed road segment.
 */
public record IncidentRequest(
        @NotBlank(message = "roadId is required")
        String roadId,

        @NotNull(message = "type is required")
        IncidentType type,

        @NotNull(message = "severity is required")
        IncidentSeverity severity,

        @Min(value = 0, message = "blockedLanes must be >= 0")
        @Max(value = 8, message = "blockedLanes must be <= 8")
        Integer blockedLanes,

        Boolean fullClosure,

        String description,

        @Min(value = 1, message = "durationTicks must be >= 1")
        @Max(value = 500, message = "durationTicks must be <= 500")
        Integer durationTicks
) {
    public int resolvedBlockedLanes() {
        return blockedLanes == null ? 1 : blockedLanes;
    }

    public boolean resolvedFullClosure() {
        return Boolean.TRUE.equals(fullClosure);
    }

    public int resolvedDurationTicks() {
        return durationTicks == null ? 12 : durationTicks;
    }
}
