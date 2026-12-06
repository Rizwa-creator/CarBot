package com.carbot.app.routing;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import com.carbot.app.vehicle.VehicleRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Route candidates from the public OSRM demo server (OpenStreetMap data, car profile, HTTPS only).
 * The response is untrusted: size, counts and every number are validated before use.
 * Limits: the demo server is meant for light use and has no vehicle restrictions or live traffic.
 */
public final class OsrmClient implements RouteProvider {
    private static final String[] BASES = {
            "https://router.project-osrm.org/route/v1/driving/",
            "https://routing.openstreetmap.de/routed-car/route/v1/driving/"
    };
    private static final int MAX_ROUTES = 3;
    private static final int MAX_POINTS = 20_000;
    private static final int MAX_CHARS = 3_000_000;

    private final String userAgent;

    public OsrmClient(String userAgent) {
        this.userAgent = userAgent;
    }

    /** Fallback provider: ignores the vehicle (the public server only knows the car profile). */
    @Override
    public List<RouteCandidate> routes(LatLon from, LatLon to, VehicleRules rules, long nowMillis)
            throws RouteException {
        return fetch(from, to);
    }

    public List<RouteCandidate> fetch(LatLon from, LatLon to) throws RouteException {
        if (!from.isValid() || !to.isValid()) throw new RouteException(RouteException.Kind.NO_ROUTE);
        RouteException lastException = new RouteException(RouteException.Kind.NETWORK);
        for (String base : BASES) {
            String url = String.format(Locale.US, base
                            + "%.6f,%.6f;%.6f,%.6f?alternatives=3&overview=full&geometries=geojson&steps=false",
                    from.lon(), from.lat(), to.lon(), to.lat());
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(10_000);
                conn.setReadTimeout(15_000);
                conn.setRequestProperty("User-Agent", userAgent);
                conn.setRequestProperty("Accept", "application/json");
                int status = conn.getResponseCode();
                if (status == 429 || status >= 500 || (status >= 300 && status < 400)) {
                    lastException = new RouteException(RouteException.Kind.SERVER);
                    continue;
                }
                InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                if (in == null) {
                    lastException = new RouteException(RouteException.Kind.SERVER);
                    continue;
                }
                return parse(readLimited(in));
            } catch (JSONException e) {
                throw new RouteException(RouteException.Kind.BAD_DATA, e);
            } catch (IOException e) {
                lastException = new RouteException(RouteException.Kind.NETWORK, e);
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        throw lastException;
    }

    private static String readLimited(InputStream in) throws IOException, RouteException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0) {
                sb.append(buf, 0, n);
                if (sb.length() > MAX_CHARS) throw new RouteException(RouteException.Kind.BAD_DATA);
            }
        }
        return sb.toString();
    }

    private static List<RouteCandidate> parse(String body) throws JSONException, RouteException {
        JSONObject root = new JSONObject(body);
        String code = root.optString("code", "");
        if (!"Ok".equals(code)) {
            throw new RouteException("NoRoute".equals(code)
                    ? RouteException.Kind.NO_ROUTE : RouteException.Kind.SERVER);
        }
        JSONArray routes = root.getJSONArray("routes");
        List<RouteCandidate> out = new ArrayList<>();
        for (int i = 0; i < routes.length() && out.size() < MAX_ROUTES; i++) {
            JSONObject r = routes.getJSONObject(i);
            double meters = r.getDouble("distance");
            double seconds = r.getDouble("duration");
            if (!(Double.isFinite(meters) && Double.isFinite(seconds)
                    && meters > 0 && meters < 5_000_000 && seconds >= 0 && seconds < 10_000_000)) continue;
            JSONArray coords = r.getJSONObject("geometry").getJSONArray("coordinates");
            if (coords.length() < 2 || coords.length() > MAX_POINTS) continue;
            List<LatLon> pts = new ArrayList<>(coords.length());
            boolean ok = true;
            for (int j = 0; j < coords.length() && ok; j++) {
                JSONArray p = coords.getJSONArray(j);                    // GeoJSON order: [lon, lat]
                LatLon ll = new LatLon(p.getDouble(1), p.getDouble(0));
                if (ll.isValid()) pts.add(ll); else ok = false;
            }
            if (!ok || isDuplicate(out, meters, seconds)) continue;
            out.add(new RouteCandidate(pts, meters, seconds));
        }
        if (out.isEmpty()) throw new RouteException(RouteException.Kind.NO_ROUTE);
        return out;
    }

    private static boolean isDuplicate(List<RouteCandidate> list, double meters, double seconds) {
        for (RouteCandidate c : list) {
            if (Math.abs(c.meters - meters) < 5 && Math.abs(c.seconds - seconds) < 2) return true;
        }
        return false;
    }
}
