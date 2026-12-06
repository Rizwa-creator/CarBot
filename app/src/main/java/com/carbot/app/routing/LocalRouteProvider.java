package com.carbot.app.routing;

import com.carbot.app.engine.EngineConfig;
import com.carbot.app.engine.EngineException;
import com.carbot.app.engine.EngineRoute;
import com.carbot.app.engine.OsmGraphBuilder;
import com.carbot.app.engine.OsmSource;
import com.carbot.app.engine.OverpassQuery;
import com.carbot.app.engine.RoadGraph;
import com.carbot.app.engine.RouteEngine;
import com.carbot.app.engine.TrafficModel;
import com.carbot.app.vehicle.VehicleRules;

import java.util.ArrayList;
import java.util.List;

/** Routes computed on the phone by our own engine (A*, Dijkstra, Yen's) from OpenStreetMap data. */
public final class LocalRouteProvider implements RouteProvider {
    private final OsmSource source;
    private final TrafficModel traffic;
    private final EngineConfig cfg;
    private String lastKey;
    private RoadGraph lastGraph;

    public LocalRouteProvider(OsmSource source, TrafficModel traffic, EngineConfig cfg) {
        this.source = source;
        this.traffic = traffic;
        this.cfg = cfg;
    }

    @Override
    public synchronized List<RouteCandidate> routes(LatLon from, LatLon to, VehicleRules rules, long nowMillis)
            throws RouteException {
        try {
            OverpassQuery.Spec spec = OverpassQuery.corridor(from, to, cfg);
            RoadGraph g;
            if (lastGraph != null && spec.ql.equals(lastKey)) {
                g = lastGraph;                                          // same area again: no download, no rebuild
            } else {
                lastGraph = null;
                g = OsmGraphBuilder.build(source.load(spec), cfg);
                lastKey = spec.ql;
                lastGraph = g;
            }
            List<EngineRoute> found = RouteEngine.compute(g, from, to, rules, traffic,
                    TrafficModel.Conditions.at(nowMillis), cfg);
            if (found.isEmpty()) throw new RouteException(RouteException.Kind.NO_ROUTE);
            List<RouteCandidate> out = new ArrayList<>();
            for (EngineRoute r : found) {
                out.add(new RouteCandidate(r.points, r.meters, r.seconds, r.via, RouteSource.LOCAL_ENGINE));
            }
            return out;
        } catch (EngineException e) {
            throw new RouteException(map(e.kind), e);
        } catch (OutOfMemoryError e) {
            lastGraph = null;                                           // very large area on a small phone
            throw new RouteException(RouteException.Kind.UNSUPPORTED);
        }
    }

    private static RouteException.Kind map(EngineException.Kind k) {
        switch (k) {
            case NETWORK: return RouteException.Kind.NETWORK;
            case SERVER: return RouteException.Kind.SERVER;
            case BAD_DATA: return RouteException.Kind.BAD_DATA;
            case NO_ROUTE: return RouteException.Kind.NO_ROUTE;
            default: return RouteException.Kind.UNSUPPORTED;            // TOO_LONG, OUTSIDE_COVERAGE
        }
    }
}
