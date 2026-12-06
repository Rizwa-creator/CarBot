package com.carbot.app.engine;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Parses an Overpass JSON answer into OsmData. The answer is untrusted: bad entries are dropped. */
public final class OverpassJson {
    private static final Set<String> KEEP = Set.of("highway", "oneway", "junction", "maxspeed", "name", "ref",
            "area", "access", "vehicle", "motor_vehicle", "motorcar", "motorcycle", "hgv", "bus");

    private OverpassJson() { }

    public static OsmData parse(String json) throws EngineException {
        try {
            JSONObject root = new JSONObject(json);
            String remark = root.optString("remark", "");
            if (remark.toLowerCase().contains("error") || remark.toLowerCase().contains("timed out")) {
                throw new EngineException(EngineException.Kind.SERVER);       // partial result: do not trust it
            }
            JSONArray el = root.optJSONArray("elements");
            if (el == null) throw new EngineException(EngineException.Kind.BAD_DATA);
            OsmData data = new OsmData();
            for (int i = 0; i < el.length(); i++) {
                JSONObject e = el.optJSONObject(i);
                if (e == null) continue;
                String type = e.optString("type", "");
                if ("node".equals(type)) {
                    double lat = e.optDouble("lat", Double.NaN);
                    double lon = e.optDouble("lon", Double.NaN);
                    if (Double.isFinite(lat) && Double.isFinite(lon) && Math.abs(lat) <= 90 && Math.abs(lon) <= 180) {
                        data.nodes.put(e.getLong("id"), new double[]{lat, lon});
                    }
                } else if ("way".equals(type)) {
                    JSONArray nds = e.optJSONArray("nodes");
                    JSONObject tags = e.optJSONObject("tags");
                    if (nds == null || tags == null || nds.length() < 2) continue;
                    long[] ids = new long[nds.length()];
                    for (int k = 0; k < ids.length; k++) ids[k] = nds.getLong(k);
                    Map<String, String> t = new HashMap<>();
                    Iterator<String> keys = tags.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        if (KEEP.contains(k)) t.put(k, tags.optString(k, ""));
                    }
                    data.ways.add(new OsmData.Way(e.getLong("id"), ids, t));
                }
            }
            return data;
        } catch (JSONException ex) {
            throw new EngineException(EngineException.Kind.BAD_DATA, ex);
        }
    }
}
