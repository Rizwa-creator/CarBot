package com.carbot.app.routing;

import com.carbot.app.data.Hazard;

import java.util.List;

/** Hazards found along one route. */
public final class HazardSummary {
    public static final HazardSummary EMPTY = new HazardSummary(List.of(), List.of(), List.of());

    public final List<Hazard> potholes;
    public final List<Hazard> cameras;
    public final List<Hazard> dangerZones;

    public HazardSummary(List<Hazard> potholes, List<Hazard> cameras, List<Hazard> dangerZones) {
        this.potholes = List.copyOf(potholes);
        this.cameras = List.copyOf(cameras);
        this.dangerZones = List.copyOf(dangerZones);
    }
}
