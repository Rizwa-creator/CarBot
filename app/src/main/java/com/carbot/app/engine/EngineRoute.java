package com.carbot.app.engine;

import com.carbot.app.routing.LatLon;

import java.util.List;

/** One finished route from the engine, ready for the UI and the hazard analysis. */
public final class EngineRoute {
    public final List<LatLon> points;
    public final double meters;       // includes the short connectors to the exact start / destination
    public final double seconds;      // typical-traffic estimate for the requested hour
    public final String via;          // main road name, may be empty
    public final int[] edges;

    public EngineRoute(List<LatLon> points, double meters, double seconds, String via, int[] edges) {
        this.points = points;
        this.meters = meters;
        this.seconds = seconds;
        this.via = via;
        this.edges = edges;
    }
}
