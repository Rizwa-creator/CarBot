package com.carbot.app.routing;

import com.carbot.app.data.Hazard;
import com.carbot.app.data.HazardRepository;
import com.carbot.app.data.RoutePrefs;
import com.carbot.app.vehicle.VehicleRules;

import java.util.Collections;
import java.util.List;

/**
 * Orchestrates one route search:
 *   1. a RouteProvider proposes candidate routes (our own engine first, the online service as a fallback)
 *   2. hazards for the area are loaded (real file, or labelled sample data, or none)
 *   3. RouteAnalyzer counts potholes / cameras / danger zones along each candidate
 *   4. RouteRanker orders the candidates and recommends one for the user's preferences and vehicle
 * Run on a background thread.
 */
public final class RoutePlanner {
    private static final double AREA_MARGIN_DEG = 0.01;

    private final RouteProvider provider;
    private final HazardRepository repository;
    private final boolean sampleAllowed;

    public RoutePlanner(RouteProvider provider, HazardRepository repository, boolean sampleAllowed) {
        this.provider = provider;
        this.repository = repository;
        this.sampleAllowed = sampleAllowed;
    }

    public PlanResult plan(LatLon from, LatLon to, RoutePrefs prefs, VehicleRules rules, long nowMillis)
            throws RouteException {
        List<RouteCandidate> routes = provider.routes(from, to, rules, nowMillis);

        List<Hazard> hazards;
        DataState state;
        if (!repository.isEmpty()) {
            double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
            for (RouteCandidate r : routes) {
                for (LatLon p : r.points) {
                    minLat = Math.min(minLat, p.lat());
                    maxLat = Math.max(maxLat, p.lat());
                    minLon = Math.min(minLon, p.lon());
                    maxLon = Math.max(maxLon, p.lon());
                }
            }
            hazards = repository.forArea(minLat - AREA_MARGIN_DEG, minLon - AREA_MARGIN_DEG,
                    maxLat + AREA_MARGIN_DEG, maxLon + AREA_MARGIN_DEG);
            state = DataState.LOADED;
        } else if (sampleAllowed) {
            hazards = SampleHazards.generate(routes);
            state = DataState.SAMPLE;
        } else {
            hazards = Collections.emptyList();
            state = DataState.NONE;
        }

        for (RouteCandidate r : routes) r.setHazards(RouteAnalyzer.analyze(r.points, hazards));
        return new PlanResult(from, to, RouteRanker.rank(routes, prefs, rules.potholeFactor), state,
                routes.get(0).source, rules.potholeFactor);
    }
}
