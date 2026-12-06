package com.carbot.app.engine;

/** Road categories of the engine (OpenStreetMap "highway" values; "_link" ramps map to their parent). */
public enum RoadClass {
    MOTORWAY(100, 0.5, false),
    TRUNK(70, 1.0, false),
    PRIMARY(60, 1.0, false),
    SECONDARY(50, 1.0, false),
    TERTIARY(45, 1.0, false),
    UNCLASSIFIED(35, 0.5, false),
    RESIDENTIAL(30, 0.5, true),
    LIVING_STREET(15, 0.4, true),
    SERVICE(20, 0.3, true);

    public final double defaultKmh;       // used when the road has no maxspeed tag
    public final double trafficWeight;    // how much of the city congestion slowdown this road class feels
    public final boolean smallRoad;       // heavy vehicles are discouraged here

    RoadClass(double defaultKmh, double trafficWeight, boolean smallRoad) {
        this.defaultKmh = defaultKmh;
        this.trafficWeight = trafficWeight;
        this.smallRoad = smallRoad;
    }

    public static boolean isLink(String highway) {
        return highway != null && highway.endsWith("_link");
    }

    /** Returns null for roads the engine does not drive on (footway, path, track, ...). */
    public static RoadClass fromHighway(String highway) {
        if (highway == null) return null;
        String k = isLink(highway) ? highway.substring(0, highway.length() - 5) : highway;
        switch (k) {
            case "motorway": return MOTORWAY;
            case "trunk": return TRUNK;
            case "primary": return PRIMARY;
            case "secondary": return SECONDARY;
            case "tertiary": return TERTIARY;
            case "unclassified": return UNCLASSIFIED;
            case "residential": return RESIDENTIAL;
            case "living_street": return LIVING_STREET;
            case "service": return SERVICE;
            default: return null;
        }
    }
}
