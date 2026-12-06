package com.carbot.app.routing;

import java.util.List;

/** Small geometry helpers (meters). Local flat-earth maths is accurate enough at city scale. */
public final class GeoMath {
    private static final double EARTH_RADIUS_M = 6_371_000.0;
    private static final double M_PER_DEG = Math.PI / 180.0 * EARTH_RADIUS_M;

    private GeoMath() { }

    /** Great-circle distance (haversine). */
    public static double distance(LatLon a, LatLon b) {
        return distance(a.lat(), a.lon(), b.lat(), b.lon());
    }

    public static double distance(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double s1 = Math.sin(dLat / 2);
        double s2 = Math.sin(dLon / 2);
        double h = s1 * s1 + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * s2 * s2;
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    /** Shortest distance from point p to the segment a-b. */
    public static double distanceToSegment(LatLon p, LatLon a, LatLon b) {
        double cos = Math.cos(Math.toRadians(p.lat()));
        double ax = (a.lon() - p.lon()) * cos * M_PER_DEG;
        double ay = (a.lat() - p.lat()) * M_PER_DEG;
        double bx = (b.lon() - p.lon()) * cos * M_PER_DEG;
        double by = (b.lat() - p.lat()) * M_PER_DEG;
        double dx = bx - ax;
        double dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    public static double distanceToPolyline(LatLon p, List<LatLon> line) {
        if (line.isEmpty()) return Double.POSITIVE_INFINITY;
        if (line.size() == 1) return distance(p, line.get(0));
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < line.size() - 1; i++) {
            best = Math.min(best, distanceToSegment(p, line.get(i), line.get(i + 1)));
        }
        return best;
    }

    /** Index of the polyline vertex closest to p. */
    public static int nearestIndex(LatLon p, List<LatLon> line) {
        int best = 0;
        double bestD = Double.POSITIVE_INFINITY;
        for (int i = 0; i < line.size(); i++) {
            double d = distance(p, line.get(i));
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /** Point at the given fraction (0..1) of the polyline's length. */
    public static LatLon pointAtFraction(List<LatLon> line, double fraction) {
        if (line.isEmpty()) throw new IllegalArgumentException("empty line");
        if (line.size() == 1) return line.get(0);
        double total = 0;
        for (int i = 0; i < line.size() - 1; i++) total += distance(line.get(i), line.get(i + 1));
        if (total == 0) return line.get(0);
        double target = total * Math.max(0, Math.min(1, fraction));
        double acc = 0;
        for (int i = 0; i < line.size() - 1; i++) {
            LatLon a = line.get(i);
            LatLon b = line.get(i + 1);
            double seg = distance(a, b);
            if (seg > 0 && acc + seg >= target) {
                double t = (target - acc) / seg;
                return new LatLon(a.lat() + (b.lat() - a.lat()) * t, a.lon() + (b.lon() - a.lon()) * t);
            }
            acc += seg;
        }
        return line.get(line.size() - 1);
    }
}
