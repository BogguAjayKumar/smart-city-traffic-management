package com.smartcity.traffic.model;

import java.time.Instant;

/**
 * Represents a city intersection with a smart traffic signal controller.
 */
public class Intersection {

    private final String id;
    private final String name;
    private final String zone;
    private final int x;
    private final int y;
    private final double lat;
    private final double lng;
    private SignalPhase signalPhase = SignalPhase.NORMAL_CYCLE;
    private String preemptedByDispatchId;
    private String greenCorridorRoadId;
    private int signalCycleSeconds = 60;
    private double intersectionDelaySeconds = 18.0;
    private Instant lastUpdated = Instant.now();

    public Intersection(String id, String name, String zone, int x, int y) {
        this(id, name, zone, x, y, 17.4065, 78.4691);
    }

    public Intersection(String id, String name, String zone, int x, int y, double lat, double lng) {
        this.id = id;
        this.name = name;
        this.zone = zone;
        this.x = x;
        this.y = y;
        this.lat = lat;
        this.lng = lng;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getZone() {
        return zone;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public double getLat() {
        return lat;
    }

    public double getLng() {
        return lng;
    }

    public SignalPhase getSignalPhase() {
        return signalPhase;
    }

    public void setSignalPhase(SignalPhase signalPhase) {
        this.signalPhase = signalPhase;
        this.lastUpdated = Instant.now();
    }

    public String getPreemptedByDispatchId() {
        return preemptedByDispatchId;
    }

    public void setPreemptedByDispatchId(String preemptedByDispatchId) {
        this.preemptedByDispatchId = preemptedByDispatchId;
        this.lastUpdated = Instant.now();
    }

    public String getGreenCorridorRoadId() {
        return greenCorridorRoadId;
    }

    public void setGreenCorridorRoadId(String greenCorridorRoadId) {
        this.greenCorridorRoadId = greenCorridorRoadId;
        this.lastUpdated = Instant.now();
    }

    public int getSignalCycleSeconds() {
        return signalCycleSeconds;
    }

    public void setSignalCycleSeconds(int signalCycleSeconds) {
        this.signalCycleSeconds = signalCycleSeconds;
    }

    public double getIntersectionDelaySeconds() {
        return intersectionDelaySeconds;
    }

    public void setIntersectionDelaySeconds(double intersectionDelaySeconds) {
        this.intersectionDelaySeconds = intersectionDelaySeconds;
    }

    public Instant getLastUpdated() {
        return lastUpdated;
    }

    public boolean isPreempted() {
        return signalPhase == SignalPhase.EMERGENCY_GREEN_WAVE && preemptedByDispatchId != null;
    }

    public Intersection copy() {
        Intersection copy = new Intersection(id, name, zone, x, y, lat, lng);
        copy.signalPhase = this.signalPhase;
        copy.preemptedByDispatchId = this.preemptedByDispatchId;
        copy.greenCorridorRoadId = this.greenCorridorRoadId;
        copy.signalCycleSeconds = this.signalCycleSeconds;
        copy.intersectionDelaySeconds = this.intersectionDelaySeconds;
        copy.lastUpdated = this.lastUpdated;
        return copy;
    }
}
