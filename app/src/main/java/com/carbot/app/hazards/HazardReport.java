package com.carbot.app.hazards;

import androidx.annotation.NonNull;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.HashMap;
import java.util.Map;

/** One community hazard report (a document in the Firestore collection "hazard_reports"). */
public final class HazardReport {
    public static final String STATUS_REPORTED = "reported";
    public static final String STATUS_CONFIRMED = "confirmed";
    public static final String STATUS_RESOLVED = "resolved";

    public String id = "";
    public String category = "";
    public double lat;
    public double lng;
    public String address = "";
    public String note = "";
    public String status = STATUS_REPORTED;
    public long confirmCount;
    public long createdAt;
    public boolean aiSuggested;

    public boolean isResolved() { return STATUS_RESOLVED.equals(status); }

    public boolean isConfirmed() { return STATUS_CONFIRMED.equals(status); }

    /** Fields written when a new report is created (no id, no photo, no reporter name: nothing personal is stored). */
    @NonNull
    public Map<String, Object> toMap() {
        Map<String, Object> m = new HashMap<>();
        m.put("category", category);
        m.put("lat", lat);
        m.put("lng", lng);
        m.put("address", address);
        m.put("note", note);
        m.put("status", STATUS_REPORTED);
        m.put("confirmCount", 0L);
        m.put("createdAt", createdAt);
        m.put("aiSuggested", aiSuggested);
        return m;
    }

    /** Returns null when the document is missing a position, so a broken record never reaches the map. */
    public static HazardReport from(@NonNull DocumentSnapshot d) {
        Double lat = d.getDouble("lat");
        Double lng = d.getDouble("lng");
        String category = d.getString("category");
        if (lat == null || lng == null || category == null) return null;

        HazardReport r = new HazardReport();
        r.id = d.getId();
        r.category = category;
        r.lat = lat;
        r.lng = lng;
        r.address = orEmpty(d.getString("address"));
        r.note = orEmpty(d.getString("note"));
        String status = d.getString("status");
        r.status = status == null ? STATUS_REPORTED : status;
        Long count = d.getLong("confirmCount");
        r.confirmCount = count == null ? 0L : count;
        Long created = d.getLong("createdAt");
        r.createdAt = created == null ? 0L : created;
        Boolean ai = d.getBoolean("aiSuggested");
        r.aiSuggested = ai != null && ai;
        return r;
    }

    private static String orEmpty(String s) { return s == null ? "" : s; }
}
