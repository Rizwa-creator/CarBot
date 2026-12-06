package com.carbot.app.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns many near-identical Yen paths into a few genuinely different routes.
 *   select()          shortest distance first, fastest second, then the best-balanced ones, each of which must
 *                     share at most {@code maxOverlap} of its length with every route already chosen
 *   penaltyPaths()    if too few distinct routes exist: make roads already used more expensive and search again
 */
public final class Alternatives {
    private Alternatives() { }

    public static final class Candidate {
        public final Path path;
        public final double meters;
        public final double seconds;

        public Candidate(Path path, double meters, double seconds) {
            this.path = path;
            this.meters = meters;
            this.seconds = seconds;
        }
    }

    /** Shared length as a fraction of the shorter route. */
    public static double overlap(RoadGraph g, Path a, Path b) {
        Set<Integer> in = new HashSet<>();
        for (int e : a.edges) in.add(e);
        double shared = 0;
        double lenA = 0;
        double lenB = 0;
        for (int e : a.edges) lenA += g.length[e];
        for (int e : b.edges) {
            lenB += g.length[e];
            if (in.contains(e)) shared += g.length[e];
        }
        double denom = Math.min(lenA, lenB);
        return denom <= 0 ? 1.0 : shared / denom;
    }

    public static List<Candidate> select(RoadGraph g, List<Candidate> pool, int max, double maxOverlap,
                                         double maxDetour) {
        List<Candidate> chosen = new ArrayList<>();
        if (pool.isEmpty()) return chosen;

        Candidate shortest = pool.get(0);
        Candidate fastest = pool.get(0);
        for (Candidate c : pool) {
            if (c.meters < shortest.meters || (c.meters == shortest.meters && c.seconds < shortest.seconds)) shortest = c;
            if (c.seconds < fastest.seconds || (c.seconds == fastest.seconds && c.meters < fastest.meters)) fastest = c;
        }
        chosen.add(shortest);
        if (fastest != shortest && distinct(g, fastest, chosen, maxOverlap)) chosen.add(fastest);

        final double minM = shortest.meters;
        final double minS = fastest.seconds;
        List<Candidate> rest = new ArrayList<>(pool);
        rest.sort(Comparator.comparingDouble((Candidate c) -> c.meters / minM + c.seconds / minS));
        for (Candidate c : rest) {
            if (chosen.size() >= max) break;
            if (chosen.contains(c)) continue;
            if (c.meters > minM * maxDetour || c.seconds > minS * maxDetour) continue;
            if (distinct(g, c, chosen, maxOverlap)) chosen.add(c);
        }
        return chosen;
    }

    private static boolean distinct(RoadGraph g, Candidate c, List<Candidate> chosen, double maxOverlap) {
        for (Candidate o : chosen) if (overlap(g, c.path, o.path) > maxOverlap) return false;
        return true;
    }

    /** Extra routes by the penalty method; returned paths carry their real (unpenalised) cost. */
    public static List<Path> penaltyPaths(RoadGraph g, Search search, double[] realCost, boolean[] allowed,
                                          int source, int target, Heuristic h, List<Path> existing,
                                          double factor, int rounds) {
        double[] pen = realCost.clone();
        for (Path p : existing) for (int e : p.edges) pen[e] *= factor;
        List<Path> out = new ArrayList<>();
        for (int r = 0; r < rounds; r++) {
            Path p = search.astar(source, target, pen, allowed, h, null, null);
            if (p == null) break;
            out.add(p.withCost(realCost));
            for (int e : p.edges) pen[e] *= factor;
        }
        return out;
    }
}
