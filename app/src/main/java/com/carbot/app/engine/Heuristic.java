package com.carbot.app.engine;

import com.carbot.app.routing.GeoMath;

/** Lower bound of the remaining cost from a node to the target (must never overestimate). */
public interface Heuristic {
    double h(int node);

    Heuristic ZERO = n -> 0;

    /** Straight-line distance x the cheapest possible cost per meter. */
    static Heuristic geo(RoadGraph g, int target, double minCostPerMeter) {
        final double tl = g.lat[target];
        final double to = g.lon[target];
        return n -> GeoMath.distance(g.lat[n], g.lon[n], tl, to) * minCostPerMeter;
    }

    /** Exact remaining costs from a reverse Dijkstra run (infinity = cannot reach the target). */
    static Heuristic table(double[] distanceToTarget) {
        return n -> distanceToTarget[n];
    }

    static Heuristic max(Heuristic a, Heuristic b) {
        return n -> Math.max(a.h(n), b.h(n));
    }
}
