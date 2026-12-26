package com.smartcity.traffic.model;

/**
 * Lifecycle states of an emergency vehicle dispatch request.
 */
public enum DispatchStatus {
    PREEMPTING_CORRIDOR,
    EN_ROUTE,
    QUEUED_FOR_PREEMPTION,
    ARRIVED,
    CANCELLED
}
