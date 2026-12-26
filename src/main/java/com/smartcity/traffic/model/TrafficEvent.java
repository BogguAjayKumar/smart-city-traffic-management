package com.smartcity.traffic.model;

import java.time.Instant;

/**
 * Immutable audit log entry capturing traffic changes, routing decisions, and preemptions.
 */
public record TrafficEvent(
        long sequence,
        Instant timestamp,
        EventType type,
        String subjectId,
        String message
) {
}
