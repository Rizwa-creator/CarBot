package com.carbot.app.hazards;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** What the driver chose to see on the map, plus which reports this phone already confirmed or cleared. */
public final class HazardFilters {
    private static final String PREF = "carbot_hazard_filters";
    private static final String K_MARKERS = "markers_on";
    private static final String K_CAT = "cat_";
    private static final String K_ACTED = "acted_ids";

    private final SharedPreferences sp;

    public HazardFilters(@NonNull Context context) {
        sp = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public boolean markersOn() { return sp.getBoolean(K_MARKERS, true); }

    public void setMarkersOn(boolean on) { sp.edit().putBoolean(K_MARKERS, on).apply(); }

    public boolean isEnabled(@NonNull HazardCategory c) { return sp.getBoolean(K_CAT + c.key, true); }

    public void setEnabled(@NonNull HazardCategory c, boolean on) {
        sp.edit().putBoolean(K_CAT + c.key, on).apply();
    }

    /** Back to the defaults: everything visible. The "already acted" list is kept. */
    public void reset() {
        SharedPreferences.Editor e = sp.edit();
        e.putBoolean(K_MARKERS, true);
        for (HazardCategory c : HazardCategory.values()) e.putBoolean(K_CAT + c.key, true);
        e.apply();
    }

    public boolean hasActed(@NonNull String reportId) {
        return sp.getStringSet(K_ACTED, Collections.emptySet()).contains(reportId);
    }

    public void markActed(@NonNull String reportId) {
        Set<String> copy = new HashSet<>(sp.getStringSet(K_ACTED, Collections.emptySet()));
        copy.add(reportId);
        sp.edit().putStringSet(K_ACTED, copy).apply();
    }
}
