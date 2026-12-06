package com.carbot.app.routing;

import com.carbot.app.data.RoutePrefs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Multi-criteria ranking. Route A is always the shortest by distance.
 *
 * Standard mode with hazard preferences: every candidate gets a cost in "equivalent km":
 *   cost = km + POTHOLE_PENALTY_KM * potholes (if enabled) + DANGER_PENALTY_KM * danger zones (if enabled).
 * A longer route is only recommended when
 *   - it is within the detour limits,
 *   - it is not worse than the shortest route on any criterion the user enabled, and
 *   - its cost is strictly lower.
 * Emergency mode and "no hazard preference" simply recommend the shortest route.
 * The pothole penalty is scaled by the vehicle (a bike feels a pothole more than an SUV).
 * Camera alerts never influence the ranking (awareness only, no camera avoidance).
 */
public final class RouteRanker {
    public static final double POTHOLE_PENALTY_KM = 0.5;
    public static final double DANGER_PENALTY_KM = 3.0;
    public static final double MAX_EXTRA_DISTANCE_RATIO = 0.35;
    public static final double MAX_EXTRA_TIME_RATIO = 0.50;

    private RouteRanker() { }

    public static Ranking rank(List<RouteCandidate> candidates, RoutePrefs prefs) {
        return rank(candidates, prefs, 1.0);
    }

    /** {@code potholeFactor}: how much potholes hurt this vehicle (bike 2.0, SUV 0.8, ... see VehicleRules). */
    public static Ranking rank(List<RouteCandidate> candidates, RoutePrefs prefs, double potholeFactor) {
        if (candidates.isEmpty()) throw new IllegalArgumentException("no candidates");
        List<RouteCandidate> ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.comparingDouble((RouteCandidate r) -> r.meters)
                .thenComparingDouble(r -> r.seconds));
        RouteCandidate shortest = ordered.get(0);

        boolean emergency = prefs.priority == RoutePrefs.Priority.EMERGENCY;
        boolean hazardAware = !emergency && (prefs.fewerPotholes || prefs.avoidDanger);

        int rec = 0;
        if (hazardAware) {
            double best = cost(shortest, prefs, potholeFactor);
            for (int i = 1; i < ordered.size(); i++) {
                RouteCandidate c = ordered.get(i);
                if (!withinDetourLimits(shortest, c) || worseOnEnabledCriterion(shortest, c, prefs)) continue;
                double cc = cost(c, prefs, potholeFactor);
                if (cc < best - 1e-9) {
                    best = cc;
                    rec = i;
                }
            }
        }

        RouteCandidate chosen = ordered.get(rec);
        boolean fewerPotholes = hazardAware && prefs.fewerPotholes
                && chosen.hazards().potholes.size() < shortest.hazards().potholes.size();
        boolean fewerDanger = hazardAware && prefs.avoidDanger
                && chosen.hazards().dangerZones.size() < shortest.hazards().dangerZones.size();
        int fastest = 0;
        for (int i = 1; i < ordered.size(); i++) {
            if (ordered.get(i).seconds < ordered.get(fastest).seconds) fastest = i;
        }
        return new Ranking(ordered, rec, fastest, emergency, hazardAware, fewerPotholes, fewerDanger,
                chosen.meters - shortest.meters, chosen.seconds - shortest.seconds);
    }

    static double cost(RouteCandidate r, RoutePrefs p, double potholeFactor) {
        double c = r.meters / 1000.0;
        if (p.fewerPotholes) c += POTHOLE_PENALTY_KM * potholeFactor * r.hazards().potholes.size();
        if (p.avoidDanger) c += DANGER_PENALTY_KM * r.hazards().dangerZones.size();
        return c;
    }

    private static boolean withinDetourLimits(RouteCandidate shortest, RouteCandidate c) {
        return c.meters <= shortest.meters * (1 + MAX_EXTRA_DISTANCE_RATIO)
                && c.seconds <= shortest.seconds * (1 + MAX_EXTRA_TIME_RATIO);
    }

    private static boolean worseOnEnabledCriterion(RouteCandidate shortest, RouteCandidate c, RoutePrefs p) {
        if (p.fewerPotholes && c.hazards().potholes.size() > shortest.hazards().potholes.size()) return true;
        return p.avoidDanger && c.hazards().dangerZones.size() > shortest.hazards().dangerZones.size();
    }
}
