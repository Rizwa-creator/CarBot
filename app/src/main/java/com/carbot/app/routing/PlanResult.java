package com.carbot.app.routing;

import com.carbot.app.data.RoutePrefs;

/** Everything the UI needs after a route search. */
public final class PlanResult {
    public final LatLon from;
    public final LatLon to;
    public final Ranking ranking;
    public final DataState dataState;
    public final RouteSource source;
    public final double potholeFactor;

    public PlanResult(LatLon from, LatLon to, Ranking ranking, DataState dataState,
                      RouteSource source, double potholeFactor) {
        this.from = from;
        this.to = to;
        this.ranking = ranking;
        this.dataState = dataState;
        this.source = source;
        this.potholeFactor = potholeFactor;
    }

    /** Same routes, new preferences: no network needed. */
    public PlanResult rerank(RoutePrefs prefs) {
        return new PlanResult(from, to, RouteRanker.rank(ranking.ordered, prefs, potholeFactor),
                dataState, source, potholeFactor);
    }
}
