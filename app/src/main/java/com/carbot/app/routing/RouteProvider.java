package com.carbot.app.routing;

import com.carbot.app.vehicle.VehicleRules;

import java.util.List;

/** Something that can propose candidate routes for a vehicle at a given time. Run on a background thread. */
public interface RouteProvider {
    List<RouteCandidate> routes(LatLon from, LatLon to, VehicleRules rules, long nowMillis) throws RouteException;
}
