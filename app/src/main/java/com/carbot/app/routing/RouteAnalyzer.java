package com.carbot.app.routing;

import com.carbot.app.data.Hazard;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Finds which known hazards lie on a route. */
public final class RouteAnalyzer {
    public static final double POTHOLE_RADIUS_M = 25.0;   // pothole counts if this close to the route line
    public static final double CAMERA_RADIUS_M = 30.0;
    private static final double M_PER_DEG_LAT = 111_000.0;

    private RouteAnalyzer() { }

    public static HazardSummary analyze(List<LatLon> route, List<Hazard> hazards) {
        if (route.size() < 2 || hazards.isEmpty()) return HazardSummary.EMPTY;

        double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
        double minLon = Double.MAX_VALUE, maxLon = -Double.MAX_VALUE;
        for (LatLon p : route) {
            minLat = Math.min(minLat, p.lat());
            maxLat = Math.max(maxLat, p.lat());
            minLon = Math.min(minLon, p.lon());
            maxLon = Math.max(maxLon, p.lon());
        }

        List<Hazard> potholes = new ArrayList<>();
        List<Hazard> cameras = new ArrayList<>();
        List<Hazard> zones = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (Hazard h : hazards) {
            double reach = reachOf(h);
            double dLat = reach / M_PER_DEG_LAT;
            double dLon = reach / (M_PER_DEG_LAT * Math.max(0.1, Math.cos(Math.toRadians(h.lat))));
            // cheap bounding-box test first, exact distance only for the few that pass
            if (h.lat < minLat - dLat || h.lat > maxLat + dLat
                    || h.lon < minLon - dLon || h.lon > maxLon + dLon) continue;
            if (GeoMath.distanceToPolyline(h.latLon(), route) > reach) continue;
            if (!seen.add(h.id)) continue;                       // same report counted once
            switch (h.type) {
                case POTHOLE: potholes.add(h); break;
                case CAMERA: cameras.add(h); break;
                default: zones.add(h); break;
            }
        }
        return new HazardSummary(potholes, cameras, zones);
    }

    private static double reachOf(Hazard h) {
        switch (h.type) {
            case POTHOLE: return POTHOLE_RADIUS_M;
            case CAMERA: return CAMERA_RADIUS_M;
            default: return h.radiusM;
        }
    }
}
