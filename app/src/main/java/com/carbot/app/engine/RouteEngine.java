package com.carbot.app.engine;

import com.carbot.app.routing.GeoMath;
import com.carbot.app.routing.LatLon;
import com.carbot.app.vehicle.VehicleRules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The route-finding pipeline on a RoadGraph:
 *
 *   1. cost models        distance (meters) and traffic-aware time (seconds) for this vehicle;
 *                         edges the vehicle may not use are excluded (vehicle-constraint filtering)
 *   2. snap               start / destination -> nearest usable graph nodes
 *   3. Dijkstra (reverse) exact remaining cost of every node, once per cost model
 *   4. Yen + A*           K cheapest loop-free paths per cost model, spur searches guided by step 3
 *   5. diversify          keep a few genuinely different routes (shortest, fastest, balanced)
 *   6. penalty method     only if step 5 left fewer routes than wanted
 */
public final class RouteEngine {
    private RouteEngine() { }

    public static List<EngineRoute> compute(RoadGraph g, LatLon from, LatLon to, VehicleRules rules,
                                            TrafficModel traffic, TrafficModel.Conditions cond,
                                            EngineConfig cfg) throws EngineException {
        CostModel dist = CostModel.distance(g, rules.accessBit);
        CostModel time = CostModel.time(g, rules, traffic, cond, cfg);

        GraphSnapper snapper = new GraphSnapper(g);
        boolean[] usable = GraphSnapper.usableNodes(g, dist.allowed);
        List<Integer> sources = snapper.nearest(from.lat(), from.lon(), cfg.snapRadiusM, cfg.snapCandidates, usable);
        List<Integer> targets = snapper.nearest(to.lat(), to.lon(), cfg.snapRadiusM, cfg.snapCandidates, usable);
        if (sources.isEmpty() || targets.isEmpty()) throw new EngineException(EngineException.Kind.OUTSIDE_COVERAGE);

        Search search = new Search(g);
        int s = -1;
        int t = -1;
        double[] distToTarget = null;
        for (int cand : targets) {                       // the nearest node may sit in a cut-off fragment
            double[] d = search.distancesTo(cand, dist.cost, dist.allowed);
            for (int sc : sources) {
                if (d[sc] != Double.POSITIVE_INFINITY) {
                    s = sc;
                    break;
                }
            }
            if (s >= 0) {
                t = cand;
                distToTarget = d;
                break;
            }
        }
        if (s < 0) throw new EngineException(EngineException.Kind.NO_ROUTE);
        double[] timeToTarget = search.distancesTo(t, time.cost, time.allowed);

        Heuristic hDist = Heuristic.max(Heuristic.table(distToTarget), Heuristic.geo(g, t, dist.minCostPerMeter));
        Heuristic hTime = Heuristic.max(Heuristic.table(timeToTarget), Heuristic.geo(g, t, time.minCostPerMeter));
        long deadline = System.nanoTime() + cfg.deadlineMs * 1_000_000L;

        List<Path> paths = new ArrayList<>(Yen.kShortest(g, search, dist.cost, dist.allowed, s, t, cfg.kPerMode, hDist, deadline));
        Set<Path> have = new HashSet<>(paths);
        for (Path p : Yen.kShortest(g, search, time.cost, time.allowed, s, t, cfg.kPerMode, hTime, deadline)) {
            if (have.add(p)) paths.add(p);
        }

        List<Alternatives.Candidate> pool = toCandidates(g, paths, time.cost);
        List<Alternatives.Candidate> chosen = Alternatives.select(g, pool, cfg.maxRoutes, cfg.maxOverlap, cfg.maxDetourRatio);

        if (chosen.size() < cfg.maxRoutes) {
            List<Path> existing = new ArrayList<>();
            for (Alternatives.Candidate c : chosen) existing.add(c.path);
            for (Path p : Alternatives.penaltyPaths(g, search, time.cost, time.allowed, s, t, hTime,
                    existing, cfg.penaltyFactor, cfg.penaltyRounds)) {
                if (have.add(p)) paths.add(p);
            }
            chosen = Alternatives.select(g, toCandidates(g, paths, time.cost), cfg.maxRoutes, cfg.maxOverlap,
                    cfg.maxDetourRatio);
        }

        List<EngineRoute> out = new ArrayList<>();
        for (Alternatives.Candidate c : chosen) out.add(assemble(g, c.path, s, t, from, to, time.cost, cfg));
        return out;
    }

    private static List<Alternatives.Candidate> toCandidates(RoadGraph g, List<Path> paths, double[] timeCost) {
        List<Alternatives.Candidate> out = new ArrayList<>();
        for (Path p : paths) {
            out.add(new Alternatives.Candidate(p, p.lengthMeters(g), p.withCost(timeCost).cost));
        }
        return out;
    }

    private static EngineRoute assemble(RoadGraph g, Path p, int s, int t, LatLon from, LatLon to,
                                        double[] timeCost, EngineConfig cfg) {
        List<LatLon> pts = new ArrayList<>();
        pts.add(from);
        pts.add(new LatLon(g.lat[s], g.lon[s]));
        for (int e : p.edges) g.appendEdgePoints(e, pts, false);
        pts.add(to);

        double connectors = GeoMath.distance(from.lat(), from.lon(), g.lat[s], g.lon[s])
                + GeoMath.distance(g.lat[t], g.lon[t], to.lat(), to.lon());
        double meters = p.lengthMeters(g) + connectors;
        double seconds = p.withCost(timeCost).cost + connectors / (cfg.connectorKmh / 3.6);
        return new EngineRoute(dedupe(pts), meters, seconds, viaName(g, p), p.edges);
    }

    private static List<LatLon> dedupe(List<LatLon> pts) {
        List<LatLon> out = new ArrayList<>(pts.size());
        for (LatLon p : pts) {
            if (out.isEmpty() || !out.get(out.size() - 1).equals(p)) out.add(p);
        }
        return out;
    }

    /** The road name that carries the most of the route's length. */
    static String viaName(RoadGraph g, Path p) {
        Map<Integer, Double> len = new HashMap<>();
        for (int e : p.edges) {
            int id = g.nameId[e];
            if (id != 0) len.merge(id, (double) g.length[e], Double::sum);
        }
        int best = 0;
        double bestLen = -1;
        for (Map.Entry<Integer, Double> en : len.entrySet()) {
            if (en.getValue() > bestLen) {
                bestLen = en.getValue();
                best = en.getKey();
            }
        }
        return g.names[best];
    }
}
