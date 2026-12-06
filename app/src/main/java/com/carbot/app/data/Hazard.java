package com.carbot.app.data;

import com.carbot.app.routing.LatLon;

/** A known road hazard or traffic camera. Never created from unvalidated input. */
public final class Hazard {
    public enum Type { POTHOLE, CAMERA, DANGER_ZONE }

    /** Where the report came from. Only OFFICIAL and VERIFIED are treated as confirmed. */
    public enum Source { OFFICIAL, VERIFIED, COMMUNITY, SAMPLE }

    public final String id;
    public final Type type;
    public final double lat;
    public final double lon;
    public final double radiusM;   // only meaningful for DANGER_ZONE
    public final Source source;

    public Hazard(String id, Type type, double lat, double lon, double radiusM, Source source) {
        this.id = id;
        this.type = type;
        this.lat = lat;
        this.lon = lon;
        this.radiusM = radiusM;
        this.source = source;
    }

    public LatLon latLon() { return new LatLon(lat, lon); }

    public boolean isVerified() { return source == Source.OFFICIAL || source == Source.VERIFIED; }
}
