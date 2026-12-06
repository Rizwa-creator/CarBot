package com.carbot.app.data;

/** The optional route features the user chose. Immutable. */
public final class RoutePrefs {
    public enum Priority { STANDARD, EMERGENCY }

    public static final RoutePrefs DEFAULT = new RoutePrefs(false, false, false, Priority.STANDARD);

    public final boolean fewerPotholes;
    public final boolean cameraAlerts;      // awareness alerts only, never used to avoid cameras
    public final boolean avoidDanger;
    public final Priority priority;

    public RoutePrefs(boolean fewerPotholes, boolean cameraAlerts, boolean avoidDanger, Priority priority) {
        this.fewerPotholes = fewerPotholes;
        this.cameraAlerts = cameraAlerts;
        this.avoidDanger = avoidDanger;
        this.priority = priority == null ? Priority.STANDARD : priority;
    }

    public RoutePrefs withFewerPotholes(boolean v) { return new RoutePrefs(v, cameraAlerts, avoidDanger, priority); }

    public RoutePrefs withCameraAlerts(boolean v) { return new RoutePrefs(fewerPotholes, v, avoidDanger, priority); }

    public RoutePrefs withAvoidDanger(boolean v) { return new RoutePrefs(fewerPotholes, cameraAlerts, v, priority); }

    public RoutePrefs withPriority(Priority p) { return new RoutePrefs(fewerPotholes, cameraAlerts, avoidDanger, p); }

    public boolean isDefault() {
        return !fewerPotholes && !cameraAlerts && !avoidDanger && priority == Priority.STANDARD;
    }
}
