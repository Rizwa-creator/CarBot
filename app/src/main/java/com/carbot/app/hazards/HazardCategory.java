package com.carbot.app.hazards;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.carbot.app.R;

import java.util.Locale;

/** The kinds of road hazard a driver can report (same five as the Figma "Layers and filters" sheet). */
public enum HazardCategory {
    POTHOLE("pothole", "P", R.string.cbx_cat_pothole),
    CONSTRUCTION("construction", "C", R.string.cbx_cat_construction),
    ACCIDENT("accident", "A", R.string.cbx_cat_accident),
    WATERLOGGING("waterlogging", "W", R.string.cbx_cat_waterlogging),
    DANGEROUS_AREA("dangerous_area", "D", R.string.cbx_cat_dangerous_area);

    /** Value stored in Firestore. */
    public final String key;
    /** One letter drawn inside the map marker, so the marker never relies on colour alone. */
    public final String initial;
    @StringRes
    public final int label;

    HazardCategory(String key, String initial, @StringRes int label) {
        this.key = key;
        this.initial = initial;
        this.label = label;
    }

    @Nullable
    public static HazardCategory fromKey(@Nullable String key) {
        if (key == null) return null;
        for (HazardCategory c : values()) {
            if (c.key.equals(key)) return c;
        }
        return null;
    }

    /** Reads the one-word answer of the AI photo check; returns null for "none" or anything unknown. */
    @Nullable
    public static HazardCategory fromAi(@Nullable String raw) {
        if (raw == null) return null;
        String s = raw.toLowerCase(Locale.ROOT).replace(' ', '_');
        for (HazardCategory c : values()) {
            if (s.contains(c.key)) return c;
        }
        return null;
    }
}
