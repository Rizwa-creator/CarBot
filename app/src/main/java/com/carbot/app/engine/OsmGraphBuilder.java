package com.carbot.app.engine;

import com.carbot.app.routing.GeoMath;
import com.carbot.app.vehicle.Access;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OpenStreetMap -> RoadGraph.
 * Only junctions and dead ends become graph nodes; the road shape in between is kept on the edge.
 * Access rules come from the OSM tags (access, vehicle, motor_vehicle, motorcar, motorcycle, hgv, bus),
 * plus the configurable motorway rule for two- and three-wheelers.
 */
public final class OsmGraphBuilder {
    private static final Pattern SPEED = Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s*(mph|km/h|kmh|kph)?$");

    private OsmGraphBuilder() { }

    public static RoadGraph build(OsmData osm, EngineConfig cfg) {
        List<OsmData.Way> ways = new ArrayList<>();
        Map<Long, Integer> uses = new HashMap<>();
        for (OsmData.Way w : osm.ways) {
            RoadClass cls = RoadClass.fromHighway(w.tags.get("highway"));
            if (cls == null || w.nodes.length < 2 || "yes".equals(w.tags.get("area"))) continue;
            if (accessMask(w.tags, cls, cfg) == 0) continue;
            ways.add(w);
            for (int i = 0; i < w.nodes.length; i++) {
                boolean end = i == 0 || i == w.nodes.length - 1;
                uses.merge(w.nodes[i], end ? 2 : 1, Integer::sum);       // endpoints always count as junctions
            }
        }

        RoadGraph.Builder b = RoadGraph.builder();
        Map<Long, Integer> index = new HashMap<>();
        for (OsmData.Way w : ways) {
            RoadClass cls = RoadClass.fromHighway(w.tags.get("highway"));
            int mask = accessMask(w.tags, cls, cfg);
            double speed = speedKmh(w.tags, cls);
            int dir = onewayDirection(w.tags, cls);
            String name = w.tags.containsKey("name") ? w.tags.get("name") : w.tags.getOrDefault("ref", "");

            boolean have = false;
            int startNode = -1;
            double len = 0;
            List<double[]> mid = new ArrayList<>();
            double pLat = 0;
            double pLon = 0;
            for (long id : w.nodes) {
                double[] c = osm.nodes.get(id);
                if (c == null) {                          // node outside the downloaded area: cut the way here
                    have = false;
                    continue;
                }
                boolean junction = uses.get(id) >= 2;
                if (have) {
                    len += GeoMath.distance(pLat, pLon, c[0], c[1]);
                    if (junction) {
                        int endNode = node(b, index, id, c);
                        emit(b, startNode, endNode, len, speed, cls, mask, name, mid, dir);
                        startNode = endNode;
                        len = 0;
                        mid.clear();
                    } else {
                        mid.add(c);
                    }
                } else if (junction) {
                    startNode = node(b, index, id, c);
                    have = true;
                    len = 0;
                    mid.clear();
                }
                pLat = c[0];
                pLon = c[1];
            }
        }
        return b.build();
    }

    private static int node(RoadGraph.Builder b, Map<Long, Integer> index, long id, double[] c) {
        Integer i = index.get(id);
        if (i == null) {
            i = b.addNode(c[0], c[1]);
            index.put(id, i);
        }
        return i;
    }

    private static void emit(RoadGraph.Builder b, int from, int to, double len, double speed, RoadClass cls,
                             int mask, String name, List<double[]> mid, int dir) {
        if (from == to) return;                                   // closed loop on itself: useless for routing
        int n = mid.size();
        double[] la = new double[n];
        double[] lo = new double[n];
        for (int i = 0; i < n; i++) {
            la[i] = mid.get(i)[0];
            lo[i] = mid.get(i)[1];
        }
        if (dir >= 0) b.addEdge(from, to, len, speed, cls, mask, name, la, lo);
        if (dir <= 0) {
            double[] ra = new double[n];
            double[] ro = new double[n];
            for (int i = 0; i < n; i++) {
                ra[i] = la[n - 1 - i];
                ro[i] = lo[n - 1 - i];
            }
            b.addEdge(to, from, len, speed, cls, mask, name, ra, ro);
        }
    }

    /** 1 = forward only, -1 = backward only, 0 = both directions. */
    public static int onewayDirection(Map<String, String> t, RoadClass cls) {
        String v = t.get("oneway");
        if (v != null) {
            switch (v.toLowerCase(Locale.ROOT)) {
                case "yes": case "true": case "1": return 1;
                case "-1": case "reverse": return -1;
                case "no": case "false": case "0": return 0;
                default: break;
            }
        }
        if ("roundabout".equals(t.get("junction"))) return 1;
        String hw = t.get("highway");
        return cls == RoadClass.MOTORWAY && hw != null && hw.startsWith("motorway") ? 1 : 0;
    }

    public static double speedKmh(Map<String, String> t, RoadClass cls) {
        double v = parseMaxspeed(t.get("maxspeed"));
        if (Double.isNaN(v)) {
            v = cls.defaultKmh * (RoadClass.isLink(t.get("highway")) ? 0.8 : 1.0);
        }
        return v;
    }

    /** "60", "60 km/h", "40 mph" -> km/h; anything unusable -> NaN. */
    public static double parseMaxspeed(String s) {
        if (s == null) return Double.NaN;
        String first = s.split(";")[0].trim().toLowerCase(Locale.ROOT);
        Matcher m = SPEED.matcher(first);
        if (!m.matches()) return Double.NaN;
        double v = Double.parseDouble(m.group(1));
        if ("mph".equals(m.group(2))) v *= 1.609344;
        return v >= 5 && v <= 130 ? v : Double.NaN;
    }

    /** Which vehicle classes may drive on this way (Access bit flags). */
    public static int accessMask(Map<String, String> t, RoadClass cls, EngineConfig cfg) {
        int mask = Access.ALL;
        if (cfg.motorwayBansSlowVehicles && cls == RoadClass.MOTORWAY) {
            mask &= ~(Access.TWO_WHEELER | Access.THREE_WHEELER);
        }
        mask = deny(mask, t.get("access"), Access.ALL);
        mask = deny(mask, t.get("vehicle"), Access.ALL);
        mask = deny(mask, t.get("motor_vehicle"), Access.ALL);
        mask = specific(mask, t.get("motorcar"), Access.CAR);
        mask = specific(mask, t.get("motorcycle"), Access.TWO_WHEELER);
        mask = specific(mask, t.get("hgv"), Access.HGV);
        mask = specific(mask, t.get("bus"), Access.BUS);
        return mask;
    }

    private static int deny(int mask, String v, int bits) {
        return "no".equals(v) || "private".equals(v) ? mask & ~bits : mask;
    }

    private static int specific(int mask, String v, int bits) {
        if (v == null) return mask;
        switch (v) {
            case "no": case "private": return mask & ~bits;
            case "yes": case "designated": case "permissive": case "destination": case "delivery": return mask | bits;
            default: return mask;
        }
    }
}
