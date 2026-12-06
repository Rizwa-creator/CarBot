package com.carbot.app.routing;

import com.carbot.app.vehicle.VehicleRules;

import java.util.List;

/**
 * Uses the primary provider; if it cannot work (no map data, server down, trip too long) tries the fallback.
 * "No route" from the primary is final: it means no road is open to this vehicle, and a fallback that ignores
 * vehicle restrictions must not paper over that.
 */
public final class FallbackProvider implements RouteProvider {
    private final RouteProvider primary;
    private final RouteProvider fallback;

    public FallbackProvider(RouteProvider primary, RouteProvider fallback) {
        this.primary = primary;
        this.fallback = fallback;
    }

    @Override
    public List<RouteCandidate> routes(LatLon from, LatLon to, VehicleRules rules, long nowMillis)
            throws RouteException {
        try {
            return primary.routes(from, to, rules, nowMillis);
        } catch (RouteException e) {
            if (e.kind == RouteException.Kind.NO_ROUTE) throw e;
            return fallback.routes(from, to, rules, nowMillis);
        }
    }
}
