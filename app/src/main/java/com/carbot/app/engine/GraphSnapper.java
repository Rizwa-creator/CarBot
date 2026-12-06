package com.carbot.app.engine;

import com.carbot.app.routing.GeoMath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Finds the graph nodes nearest to a point (grid index), restricted to nodes a vehicle can really use. */
public final class GraphSnapper {
    private static final double CELL_DEG = 0.005;                 // ~550 m

    private final RoadGraph g;
    private final Map<Long, List<Integer>> cells = new HashMap<>();

    public GraphSnapper(RoadGraph g) {
        this.g = g;
        for (int n = 0; n < g.nodeCount; n++) {
            cells.computeIfAbsent(key(cell(g.lat[n]), cell(g.lon[n])), k -> new ArrayList<>()).add(n);
        }
    }

    /** Nodes with at least one allowed edge leaving AND one arriving, so a trip can start and end there. */
    public static boolean[] usableNodes(RoadGraph g, boolean[] allowedEdge) {
        boolean[] usable = new boolean[g.nodeCount];
        boolean[] hasOut = new boolean[g.nodeCount];
        boolean[] hasIn = new boolean[g.nodeCount];
        for (int e = 0; e < g.edgeCount; e++) {
            if (!allowedEdge[e]) continue;
            hasOut[g.from[e]] = true;
            hasIn[g.to[e]] = true;
        }
        for (int n = 0; n < g.nodeCount; n++) usable[n] = hasOut[n] && hasIn[n];
        return usable;
    }

    /** Up to {@code k} nearest usable nodes within {@code maxM} meters, nearest first. */
    public List<Integer> nearest(double lat, double lon, double maxM, int k, boolean[] usable) {
        int r = (int) Math.ceil(maxM / (CELL_DEG * 111_000.0 * Math.max(0.2, Math.cos(Math.toRadians(lat))))) + 1;
        long cx = cell(lat);
        long cy = cell(lon);
        List<double[]> found = new ArrayList<>();
        for (long dx = -r; dx <= r; dx++) {
            for (long dy = -r; dy <= r; dy++) {
                List<Integer> list = cells.get(key(cx + dx, cy + dy));
                if (list == null) continue;
                for (int n : list) {
                    if (!usable[n]) continue;
                    double d = GeoMath.distance(lat, lon, g.lat[n], g.lon[n]);
                    if (d <= maxM) found.add(new double[]{d, n});
                }
            }
        }
        found.sort((a, b) -> Double.compare(a[0], b[0]));
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < found.size() && out.size() < k; i++) out.add((int) found.get(i)[1]);
        return out;
    }

    private static long cell(double deg) {
        return (long) Math.floor(deg / CELL_DEG);
    }

    private static long key(long a, long b) {
        return (a << 32) ^ (b & 0xffffffffL);
    }
}
