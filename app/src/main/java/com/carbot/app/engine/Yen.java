package com.carbot.app.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Yen's algorithm: the K cheapest loop-free paths between two nodes, in increasing cost order.
 * Each new path is a "spur" off an earlier one: keep its first i edges (the root), forbid the edges
 * that earlier paths took after the same root, forbid revisiting root nodes, and find the cheapest
 * way to the target from the spur node with A*.
 */
public final class Yen {
    private Yen() { }

    public static List<Path> kShortest(RoadGraph g, Search search, double[] cost, boolean[] allowed,
                                       int source, int target, int k, Heuristic h, long deadlineNanos) {
        List<Path> accepted = new ArrayList<>();
        Path first = search.astar(source, target, cost, allowed, h, null, null);
        if (first == null) return accepted;
        accepted.add(first);

        PriorityQueue<Path> candidates = new PriorityQueue<>((a, b) -> Double.compare(a.cost, b.cost));
        Set<Path> known = new HashSet<>();
        known.add(first);
        boolean[] blockedEdge = new boolean[g.edgeCount];
        boolean[] blockedNode = new boolean[g.nodeCount];

        outer:
        while (accepted.size() < k) {
            Path prev = accepted.get(accepted.size() - 1);
            int[] nodes = prev.nodes(g);
            double rootCost = 0;
            for (int i = 0; i < prev.edges.length; i++) {
                if (System.nanoTime() > deadlineNanos) break outer;
                int spur = nodes[i];

                List<Integer> blockedHere = new ArrayList<>();
                for (Path p : accepted) {
                    if (p.edges.length > i && samePrefix(p.edges, prev.edges, i)) {
                        int e = p.edges[i];
                        if (!blockedEdge[e]) {
                            blockedEdge[e] = true;
                            blockedHere.add(e);
                        }
                    }
                }
                for (int j = 0; j < i; j++) blockedNode[nodes[j]] = true;

                Path spurPath = search.astar(spur, target, cost, allowed, h, blockedEdge, blockedNode);

                for (int e : blockedHere) blockedEdge[e] = false;
                for (int j = 0; j < i; j++) blockedNode[nodes[j]] = false;

                if (spurPath != null) {
                    int[] edges = new int[i + spurPath.edges.length];
                    System.arraycopy(prev.edges, 0, edges, 0, i);
                    System.arraycopy(spurPath.edges, 0, edges, i, spurPath.edges.length);
                    Path total = new Path(edges, rootCost + spurPath.cost, source, target);
                    if (known.add(total)) candidates.add(total);
                }
                rootCost += cost[prev.edges[i]];
            }
            if (candidates.isEmpty()) break;
            accepted.add(candidates.poll());
        }
        return accepted;
    }

    private static boolean samePrefix(int[] a, int[] b, int n) {
        for (int i = 0; i < n; i++) if (a[i] != b[i]) return false;
        return true;
    }
}
