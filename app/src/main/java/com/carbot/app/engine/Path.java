package com.carbot.app.engine;

import java.util.Arrays;

/** A path as a list of edge ids. Two paths are equal when they use the same edges in the same order. */
public final class Path {
    public final int[] edges;
    public final double cost;
    public final int source;
    public final int target;

    public Path(int[] edges, double cost, int source, int target) {
        this.edges = edges;
        this.cost = cost;
        this.source = source;
        this.target = target;
    }

    /** Node ids along the path (edges.length + 1 entries). */
    public int[] nodes(RoadGraph g) {
        int[] n = new int[edges.length + 1];
        n[0] = source;
        for (int i = 0; i < edges.length; i++) n[i + 1] = g.to[edges[i]];
        return n;
    }

    /** Same edges, cost measured with another cost array. */
    public Path withCost(double[] costs) {
        double c = 0;
        for (int e : edges) c += costs[e];
        return new Path(edges, c, source, target);
    }

    public double lengthMeters(RoadGraph g) {
        double m = 0;
        for (int e : edges) m += g.length[e];
        return m;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Path && Arrays.equals(edges, ((Path) o).edges);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(edges);
    }
}
