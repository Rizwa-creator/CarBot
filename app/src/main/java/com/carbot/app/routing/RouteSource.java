package com.carbot.app.routing;

/** Which engine produced the routes (shown to the user so the numbers are not over-trusted). */
public enum RouteSource {
    LOCAL_ENGINE,      // computed on this phone: A*, Dijkstra and Yen's on OpenStreetMap roads + Lahore traffic profile
    ONLINE_SERVICE     // fallback: public OSRM server (car profile, no vehicle restrictions, no traffic)
}
