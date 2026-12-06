package com.carbot.app.map;

import com.google.android.gms.maps.model.LatLng;

/**
 * A latitude/longitude pair. Same method names as the old OpenStreetMap GeoPoint,
 * so the rest of the app keeps working unchanged after the switch to Google Maps.
 */
public final class GeoPoint {
    private final double latitude;
    private final double longitude;

    public GeoPoint(double latitude, double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public double getLatitude() { return latitude; }

    public double getLongitude() { return longitude; }

    public LatLng toLatLng() { return new LatLng(latitude, longitude); }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof GeoPoint)) return false;
        GeoPoint g = (GeoPoint) o;
        return Double.compare(latitude, g.latitude) == 0 && Double.compare(longitude, g.longitude) == 0;
    }

    @Override
    public int hashCode() {
        return 31 * Double.hashCode(latitude) + Double.hashCode(longitude);
    }

    @Override
    public String toString() { return latitude + "," + longitude; }
}
