package com.carbot.app.engine;

import java.util.Arrays;

/**
 * Shortest-path searches on a RoadGraph. Buffers are reused between calls (version stamps instead of
 * clearing arrays), because Yen's algorithm runs hundreds of short searches. Not thread-safe.
 *
 *   astar(...)           A* with any admissible, consistent heuristic; supports blocked edges / nodes
 *   dijkstra(...)        plain Dijkstra = A* with a zero heuristic (reference / fallback)
 *   distancesTo(...)     reverse Dijkstra from the target: exact remaining cost of every node, which
 *                        then serves as a perfect heuristic for all of Yen's spur searches
 */
public final class Search {
    private final RoadGraph g;
    private final double[] gScore;
    private final int[] parentEdge;
    private final int[] seen;
    private final int[] closed;
    private int version;
    private final Heap heap = new Heap();

    public Search(RoadGraph g) {
        this.g = g;
        this.gScore = new double[g.nodeCount];
        this.parentEdge = new int[g.nodeCount];
        this.seen = new int[g.nodeCount];
        this.closed = new int[g.nodeCount];
    }

    public Path dijkstra(int source, int target, double[] cost, boolean[] allowed) {
        return astar(source, target, cost, allowed, Heuristic.ZERO, null, null);
    }

    /** blockedEdge / blockedNode may be null. Returns null when the target cannot be reached. */
    public Path astar(int source, int target, double[] cost, boolean[] allowed, Heuristic h,
                      boolean[] blockedEdge, boolean[] blockedNode) {
        version++;
        heap.clear();
        gScore[source] = 0;
        parentEdge[source] = -1;
        seen[source] = version;
        heap.push(h.h(source), source);

        while (!heap.isEmpty()) {
            int u = heap.pop();
            if (closed[u] == version) continue;
            closed[u] = version;
            if (u == target) return build(source, target);
            double gu = gScore[u];
            for (int i = g.outStart[u]; i < g.outStart[u + 1]; i++) {
                int e = g.outEdges[i];
                if (!allowed[e] || (blockedEdge != null && blockedEdge[e])) continue;
                int v = g.to[e];
                if (closed[v] == version || (blockedNode != null && blockedNode[v])) continue;
                double ng = gu + cost[e];
                if (seen[v] != version || ng < gScore[v]) {
                    double hv = h.h(v);
                    if (hv == Double.POSITIVE_INFINITY) continue;          // cannot reach the target from v
                    seen[v] = version;
                    gScore[v] = ng;
                    parentEdge[v] = e;
                    heap.push(ng + hv, v);
                }
            }
        }
        return null;
    }

    private Path build(int source, int target) {
        int n = 0;
        for (int v = target; v != source; v = g.from[parentEdge[v]]) n++;
        int[] edges = new int[n];
        int v = target;
        for (int i = n - 1; i >= 0; i--) {
            edges[i] = parentEdge[v];
            v = g.from[parentEdge[v]];
        }
        return new Path(edges, gScore[target], source, target);
    }

    /** Cost of the cheapest path from every node to {@code target} (infinity if none). */
    public double[] distancesTo(int target, double[] cost, boolean[] allowed) {
        double[] d = new double[g.nodeCount];
        Arrays.fill(d, Double.POSITIVE_INFINITY);
        d[target] = 0;
        heap.clear();
        heap.push(0, target);
        while (!heap.isEmpty()) {
            double k = heap.peekKey();
            int v = heap.pop();
            if (k > d[v]) continue;                                       // stale entry
            for (int i = g.inStart[v]; i < g.inStart[v + 1]; i++) {
                int e = g.inEdges[i];
                if (!allowed[e]) continue;
                int u = g.from[e];
                double nd = d[v] + cost[e];
                if (nd < d[u]) {
                    d[u] = nd;
                    heap.push(nd, u);
                }
            }
        }
        return d;
    }
}
