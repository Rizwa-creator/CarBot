package com.carbot.app.engine;

import com.carbot.app.routing.GeoMath;
import com.carbot.app.routing.LatLon;

import java.util.Locale;

/**
 * Builds the Overpass (OpenStreetMap) query for one trip:
 *   - main roads (motorway .. tertiary) over the whole trip box, plus a margin
 *   - every street (unclassified, residential, living_street) within a radius of the start and the destination
 * Coordinates are rounded outward to ~100 m so repeated trips in the same area reuse the cached download.
 */
public final class OverpassQuery {
    public static final class Spec {
        public final String ql;
        public final double south, west, north, east;

        Spec(String ql, double south, double west, double north, double east) {
            this.ql = ql;
            this.south = south;
            this.west = west;
            this.north = north;
            this.east = east;
        }
    }

    private OverpassQuery() { }

    public static Spec corridor(LatLon from, LatLon to, EngineConfig cfg) throws EngineException {
        double dist = GeoMath.distance(from, to);
        if (dist > cfg.maxTripKm * 1000.0) throw new EngineException(EngineException.Kind.TOO_LONG);

        double margin = Math.max(cfg.corridorMarginM, 0.2 * dist);
        double midLat = (from.lat() + to.lat()) / 2;
        double dLat = margin / 111_000.0;
        double dLon = margin / (111_000.0 * Math.max(0.2, Math.cos(Math.toRadians(midLat))));
        double south = floor3(Math.min(from.lat(), to.lat()) - dLat);
        double north = ceil3(Math.max(from.lat(), to.lat()) + dLat);
        double west = floor3(Math.min(from.lon(), to.lon()) - dLon);
        double east = ceil3(Math.max(from.lon(), to.lon()) + dLon);

        double fLat = round3(from.lat());
        double fLon = round3(from.lon());
        double tLat = round3(to.lat());
        double tLon = round3(to.lon());
        int r = (int) cfg.localRadiusM;
        String ql = String.format(Locale.US,
                "[out:json][timeout:60][maxsize:67108864];"
                        + "("
                        + "way[\"highway\"~\"^(motorway|trunk|primary|secondary|tertiary)(_link)?$\"](%.3f,%.3f,%.3f,%.3f);"
                        + "way[\"highway\"~\"^(unclassified|residential|living_street)$\"](around:%d,%.3f,%.3f);"
                        + "way[\"highway\"~\"^(unclassified|residential|living_street)$\"](around:%d,%.3f,%.3f);"
                        + ")->.w;"
                        + ".w out body qt;"
                        + "node(w.w);"
                        + "out skel qt;",
                south, west, north, east, r, fLat, fLon, r, tLat, tLon);
        return new Spec(ql, south, west, north, east);
    }

    private static double floor3(double v) {
        return Math.floor(v * 1000.0) / 1000.0;
    }

    private static double ceil3(double v) {
        return Math.ceil(v * 1000.0) / 1000.0;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
