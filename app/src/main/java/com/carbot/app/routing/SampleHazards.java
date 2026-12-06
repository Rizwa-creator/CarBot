package com.carbot.app.routing;

import com.carbot.app.data.Hazard;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** DEMO data only: deterministic fake reports placed on the candidate routes. Always labelled SAMPLE. */
public final class SampleHazards {
    private SampleHazards() { }

    public static List<Hazard> generate(List<RouteCandidate> routes) {
        List<Hazard> out = new ArrayList<>();
        for (int r = 0; r < routes.size(); r++) {
            RouteCandidate rc = routes.get(r);
            List<LatLon> pts = rc.points;
            LatLon mid = pts.get(pts.size() / 2);
            long seed = Double.doubleToLongBits(rc.meters) * 31L
                    + Double.doubleToLongBits(mid.lat()) * 17L + Double.doubleToLongBits(mid.lon());
            Random rnd = new Random(seed);
            add(out, pts, rnd, r, "pothole", Hazard.Type.POTHOLE, rnd.nextInt(4), 0);
            add(out, pts, rnd, r, "camera", Hazard.Type.CAMERA, rnd.nextInt(3), 0);
            add(out, pts, rnd, r, "zone", Hazard.Type.DANGER_ZONE, rnd.nextInt(3) == 0 ? 1 : 0, 120);
        }
        return out;
    }

    private static void add(List<Hazard> out, List<LatLon> pts, Random rnd, int route, String kind,
                            Hazard.Type type, int count, double radius) {
        for (int k = 0; k < count; k++) {
            int idx = (int) (pts.size() * (0.1 + 0.8 * rnd.nextDouble()));
            idx = Math.max(0, Math.min(pts.size() - 1, idx));
            LatLon p = pts.get(idx);
            out.add(new Hazard("sample-" + route + "-" + kind + "-" + k, type, p.lat(), p.lon(),
                    radius, Hazard.Source.SAMPLE));
        }
    }
}
