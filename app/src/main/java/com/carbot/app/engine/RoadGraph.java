package com.carbot.app.engine;

import com.carbot.app.routing.LatLon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Directed road graph in compact array form (CSR adjacency, forward and reverse).
 * Nodes are junctions / dead ends; an edge is the road piece between two of them and keeps its
 * intermediate shape points so routes can be drawn accurately.
 */
public final class RoadGraph {
    public final int nodeCount;
    public final int edgeCount;
    public final double[] lat;
    public final double[] lon;
    public final int[] from;
    public final int[] to;
    public final float[] length;          // meters
    public final float[] baseSpeed;       // km/h before vehicle and traffic effects
    public final byte[] roadClass;        // RoadClass ordinal
    public final byte[] access;           // vehicle.Access bit flags
    public final int[] nameId;            // index into names, 0 = unnamed
    public final String[] names;
    public final int[] outStart;
    public final int[] outEdges;
    public final int[] inStart;
    public final int[] inEdges;
    private final int[] geomStart;
    private final double[] geomLat;
    private final double[] geomLon;

    private RoadGraph(Builder b) {
        nodeCount = b.lat.size;
        edgeCount = b.from.size;
        lat = b.lat.toArray();
        lon = b.lon.toArray();
        from = b.from.toArray();
        to = b.to.toArray();
        length = b.length.toArray();
        baseSpeed = b.speed.toArray();
        roadClass = new byte[edgeCount];
        access = new byte[edgeCount];
        for (int e = 0; e < edgeCount; e++) {
            roadClass[e] = (byte) b.cls.get(e);
            access[e] = (byte) b.acc.get(e);
        }
        nameId = b.name.toArray();
        names = b.names.toArray(new String[0]);
        geomStart = new int[edgeCount + 1];
        for (int e = 0; e < edgeCount; e++) geomStart[e] = b.geomStart.get(e);
        geomStart[edgeCount] = b.gLat.size;
        geomLat = b.gLat.toArray();
        geomLon = b.gLon.toArray();

        outStart = new int[nodeCount + 1];
        inStart = new int[nodeCount + 1];
        for (int e = 0; e < edgeCount; e++) {
            outStart[from[e] + 1]++;
            inStart[to[e] + 1]++;
        }
        for (int i = 0; i < nodeCount; i++) {
            outStart[i + 1] += outStart[i];
            inStart[i + 1] += inStart[i];
        }
        outEdges = new int[edgeCount];
        inEdges = new int[edgeCount];
        int[] po = Arrays.copyOf(outStart, nodeCount);
        int[] pi = Arrays.copyOf(inStart, nodeCount);
        for (int e = 0; e < edgeCount; e++) {
            outEdges[po[from[e]]++] = e;
            inEdges[pi[to[e]]++] = e;
        }
    }

    public RoadClass roadClassOf(int edge) {
        return RoadClass.values()[roadClass[edge]];
    }

    /** Appends the points of an edge in travel direction: optionally the start node, shape points, end node. */
    public void appendEdgePoints(int e, List<LatLon> out, boolean includeFrom) {
        if (includeFrom) out.add(new LatLon(lat[from[e]], lon[from[e]]));
        for (int i = geomStart[e]; i < geomStart[e + 1]; i++) out.add(new LatLon(geomLat[i], geomLon[i]));
        out.add(new LatLon(lat[to[e]], lon[to[e]]));
    }

    public static Builder builder() {
        return new Builder();
    }

    // ------------------------------------------------------------------ builder

    public static final class Builder {
        private final DList lat = new DList();
        private final DList lon = new DList();
        private final IList from = new IList();
        private final IList to = new IList();
        private final FList length = new FList();
        private final FList speed = new FList();
        private final IList cls = new IList();
        private final IList acc = new IList();
        private final IList name = new IList();
        private final IList geomStart = new IList();
        private final DList gLat = new DList();
        private final DList gLon = new DList();
        private final List<String> names = new ArrayList<>(List.of(""));
        private final Map<String, Integer> nameIndex = new HashMap<>();

        public int addNode(double la, double lo) {
            lat.add(la);
            lon.add(lo);
            return lat.size - 1;
        }

        /** Shape points are the points between the two nodes (exclusive); may be null. */
        public void addEdge(int f, int t, double lengthM, double speedKmh, RoadClass c, int accessMask,
                            String roadName, double[] shapeLat, double[] shapeLon) {
            from.add(f);
            to.add(t);
            length.add((float) Math.max(lengthM, 0.1));
            speed.add((float) speedKmh);
            cls.add(c.ordinal());
            acc.add(accessMask & 0x1F);
            int id = 0;
            if (roadName != null && !roadName.isEmpty()) {
                Integer known = nameIndex.get(roadName);
                if (known == null) {
                    known = names.size();
                    names.add(roadName);
                    nameIndex.put(roadName, known);
                }
                id = known;
            }
            name.add(id);
            geomStart.add(gLat.size);
            if (shapeLat != null) {
                for (int i = 0; i < shapeLat.length; i++) {
                    gLat.add(shapeLat[i]);
                    gLon.add(shapeLon[i]);
                }
            }
        }

        public int nodeCount() {
            return lat.size;
        }

        public RoadGraph build() {
            return new RoadGraph(this);
        }
    }

    // tiny primitive lists (no boxing: graphs can have hundreds of thousands of edges)
    private static final class IList {
        int[] a = new int[1024];
        int size;

        void add(int v) {
            if (size == a.length) a = Arrays.copyOf(a, size * 2);
            a[size++] = v;
        }

        int get(int i) {
            return a[i];
        }

        int[] toArray() {
            return Arrays.copyOf(a, size);
        }
    }

    private static final class DList {
        double[] a = new double[1024];
        int size;

        void add(double v) {
            if (size == a.length) a = Arrays.copyOf(a, size * 2);
            a[size++] = v;
        }

        double[] toArray() {
            return Arrays.copyOf(a, size);
        }
    }

    private static final class FList {
        float[] a = new float[1024];
        int size;

        void add(float v) {
            if (size == a.length) a = Arrays.copyOf(a, size * 2);
            a[size++] = v;
        }

        float[] toArray() {
            return Arrays.copyOf(a, size);
        }
    }
}
