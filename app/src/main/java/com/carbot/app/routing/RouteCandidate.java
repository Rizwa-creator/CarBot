package com.carbot.app.routing;

import java.util.List;

/** One possible route, plus the hazards found along it. */
public final class RouteCandidate {
    public final List<LatLon> points;
    public final double meters;
    public final double seconds;
    public final String via;               // main road name, may be empty
    public final RouteSource source;
    private HazardSummary hazards = HazardSummary.EMPTY;

    public RouteCandidate(List<LatLon> points, double meters, double seconds) {
        this(points, meters, seconds, "", RouteSource.ONLINE_SERVICE);
    }

    public RouteCandidate(List<LatLon> points, double meters, double seconds, String via, RouteSource source) {
        this.points = List.copyOf(points);
        this.meters = meters;
        this.seconds = seconds;
        this.via = via == null ? "" : via;
        this.source = source;
    }

    public HazardSummary hazards() { return hazards; }

    void setHazards(HazardSummary h) { this.hazards = h == null ? HazardSummary.EMPTY : h; }
}
