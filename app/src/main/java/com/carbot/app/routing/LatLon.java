package com.carbot.app.routing;

/** Plain latitude/longitude pair in degrees. Android-free so the route logic is unit-testable. */
public record LatLon(double lat, double lon) {
    public boolean isValid() {
        return Double.isFinite(lat) && Double.isFinite(lon)
                && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180;
    }
}
