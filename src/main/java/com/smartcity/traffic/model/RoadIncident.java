package com.smartcity.traffic.model;

import java.time.Instant;

/**
 * Active disruption on a directed road segment.
 */
public class RoadIncident {

    private final String id;
    private final String roadId;
    private final IncidentType type;
    private final IncidentSeverity severity;
    private final int blockedLanes;
    private final boolean fullClosure;
    private final String description;
    private final Instant reportedAt;
    private int remainingTicks;

    public RoadIncident(
            String id,
            String roadId,
            IncidentType type,
            IncidentSeverity severity,
            int blockedLanes,
            boolean fullClosure,
            String description,
            Instant reportedAt,
            int remainingTicks) {
        this.id = id;
        this.roadId = roadId;
        this.type = type;
        this.severity = severity;
        this.blockedLanes = blockedLanes;
        this.fullClosure = fullClosure;
        this.description = description;
        this.reportedAt = reportedAt;
        this.remainingTicks = remainingTicks;
    }

    public String getId() {
        return id;
    }

    public String getRoadId() {
        return roadId;
    }

    public IncidentType getType() {
        return type;
    }

    public IncidentSeverity getSeverity() {
        return severity;
    }

    public int getBlockedLanes() {
        return blockedLanes;
    }

    public boolean isFullClosure() {
        return fullClosure;
    }

    public String getDescription() {
        return description;
    }

    public Instant getReportedAt() {
        return reportedAt;
    }

    public int getRemainingTicks() {
        return remainingTicks;
    }

    public void setRemainingTicks(int remainingTicks) {
        this.remainingTicks = remainingTicks;
    }

    public RoadIncident copy() {
        return new RoadIncident(
                id,
                roadId,
                type,
                severity,
                blockedLanes,
                fullClosure,
                description,
                reportedAt,
                remainingTicks
        );
    }
}
