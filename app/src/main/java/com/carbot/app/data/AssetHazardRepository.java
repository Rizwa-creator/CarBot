package com.carbot.app.data;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Hazards from assets/hazards.json. The file is treated as untrusted input: every entry is validated,
 * and anything invalid is dropped. Entries can never claim to be SAMPLE data.
 */
public final class AssetHazardRepository implements HazardRepository {
    private static final String TAG = "HazardRepo";
    private static final String FILE = "hazards.json";
    private static final int MAX_ITEMS = 5000;
    private static final int MAX_FILE_CHARS = 2_000_000;
    // plausible bounds for Pakistan: rejects typos and junk coordinates
    private static final double MIN_LAT = 23.0, MAX_LAT = 37.5, MIN_LON = 60.5, MAX_LON = 78.0;

    private final Context app;
    private List<Hazard> cache;

    public AssetHazardRepository(Context context) {
        this.app = context.getApplicationContext();
    }

    @Override
    public synchronized boolean isEmpty() {
        load();
        return cache.isEmpty();
    }

    @Override
    public synchronized List<Hazard> forArea(double minLat, double minLon, double maxLat, double maxLon) {
        load();
        List<Hazard> out = new ArrayList<>();
        for (Hazard h : cache) {
            if (h.lat >= minLat && h.lat <= maxLat && h.lon >= minLon && h.lon <= maxLon) out.add(h);
        }
        return out;
    }

    private void load() {
        if (cache != null) return;
        List<Hazard> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(app.getAssets().open(FILE), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0) {
                sb.append(buf, 0, n);
                if (sb.length() > MAX_FILE_CHARS) throw new IOException("file too large");
            }
            JSONArray arr = new JSONObject(sb.toString()).optJSONArray("hazards");
            if (arr != null) {
                for (int i = 0; i < arr.length() && out.size() < MAX_ITEMS; i++) {
                    Hazard h = parse(arr.optJSONObject(i), i);
                    if (h != null) out.add(h);
                }
            }
        } catch (IOException | JSONException e) {
            Log.w(TAG, "Hazard file missing or invalid; continuing without it");
        }
        cache = Collections.unmodifiableList(out);
    }

    private static Hazard parse(JSONObject o, int index) {
        if (o == null) return null;
        Hazard.Type type;
        try {
            type = Hazard.Type.valueOf(o.optString("type", ""));
        } catch (IllegalArgumentException e) {
            return null;
        }
        double lat = o.optDouble("lat", Double.NaN);
        double lon = o.optDouble("lon", Double.NaN);
        if (!Double.isFinite(lat) || !Double.isFinite(lon)
                || lat < MIN_LAT || lat > MAX_LAT || lon < MIN_LON || lon > MAX_LON) return null;

        String id = o.optString("id", "");
        if (!id.matches("[A-Za-z0-9._-]{1,64}")) id = "h" + index;

        Hazard.Source source;
        switch (o.optString("source", "COMMUNITY")) {
            case "OFFICIAL": source = Hazard.Source.OFFICIAL; break;
            case "VERIFIED": source = Hazard.Source.VERIFIED; break;
            default: source = Hazard.Source.COMMUNITY; break;      // unknown or "SAMPLE" -> unverified
        }

        double radius = 0;
        if (type == Hazard.Type.DANGER_ZONE) {
            radius = o.optDouble("radius_m", 100);
            if (!Double.isFinite(radius)) radius = 100;
            radius = Math.max(20, Math.min(1500, radius));
        }
        return new Hazard(id, type, lat, lon, radius, source);
    }
}
