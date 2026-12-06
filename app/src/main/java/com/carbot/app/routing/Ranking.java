package com.carbot.app.routing;

import java.util.List;

/** Routes ordered by distance (A = shortest) and which one is recommended, with the reason. */
public final class Ranking {
    public final List<RouteCandidate> ordered;
    public final int recommended;
    public final int fastest;               // index of the route with the smallest estimated time
    public final boolean emergency;
    public final boolean hazardAware;
    public final boolean fewerPotholes;
    public final boolean fewerDanger;
    public final double extraMeters;
    public final double extraSeconds;

    public Ranking(List<RouteCandidate> ordered, int recommended, int fastest, boolean emergency,
                   boolean hazardAware, boolean fewerPotholes, boolean fewerDanger,
                   double extraMeters, double extraSeconds) {
        this.ordered = List.copyOf(ordered);
        this.recommended = recommended;
        this.fastest = fastest;
        this.emergency = emergency;
        this.hazardAware = hazardAware;
        this.fewerPotholes = fewerPotholes;
        this.fewerDanger = fewerDanger;
        this.extraMeters = extraMeters;
        this.extraSeconds = extraSeconds;
    }
}
