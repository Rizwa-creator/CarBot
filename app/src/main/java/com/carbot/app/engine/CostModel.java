package com.carbot.app.engine;

import com.carbot.app.vehicle.VehicleRules;

/**
 * Per-edge costs for one search. Two kinds are used:
 *   distance : cost = length in meters
 *   time     : cost = seconds = length / (speed after vehicle cap and traffic) [x small-road multiplier] + junction delay
 * An edge is allowed only if its access flags include the vehicle's access bit.
 */
public final class CostModel {
    public final boolean[] allowed;
    public final double[] cost;
    /** Smallest cost per meter over all allowed edges: makes the straight-line A* heuristic admissible. */
    public final double minCostPerMeter;

    private CostModel(boolean[] allowed, double[] cost, double minCostPerMeter) {
        this.allowed = allowed;
        this.cost = cost;
        this.minCostPerMeter = minCostPerMeter;
    }

    public static CostModel distance(RoadGraph g, int accessBit) {
        boolean[] allowed = new boolean[g.edgeCount];
        double[] cost = new double[g.edgeCount];
        for (int e = 0; e < g.edgeCount; e++) {
            allowed[e] = (g.access[e] & accessBit) != 0;
            cost[e] = g.length[e];
        }
        return new CostModel(allowed, cost, 1.0);
    }

    public static CostModel time(RoadGraph g, VehicleRules rules, TrafficModel traffic,
                                 TrafficModel.Conditions cond, EngineConfig cfg) {
        double[] ratio = traffic.classRatios(cond, rules.congestionExponent);
        boolean[] allowed = new boolean[g.edgeCount];
        double[] cost = new double[g.edgeCount];
        double minPerMeter = Double.POSITIVE_INFINITY;
        for (int e = 0; e < g.edgeCount; e++) {
            allowed[e] = (g.access[e] & rules.accessBit) != 0;
            double kmh = Math.min(g.baseSpeed[e], rules.speedCapKmh) * ratio[g.roadClass[e]];
            kmh = Math.max(kmh, 3.0);
            double sec = g.length[e] / (kmh / 3.6);
            if (g.roadClassOf(e).smallRoad) sec *= rules.smallRoadMultiplier;
            sec += cfg.junctionDelaySec;
            cost[e] = sec;
            if (allowed[e]) minPerMeter = Math.min(minPerMeter, sec / g.length[e]);
        }
        if (!Double.isFinite(minPerMeter)) minPerMeter = 0;
        return new CostModel(allowed, cost, minPerMeter);
    }
}
