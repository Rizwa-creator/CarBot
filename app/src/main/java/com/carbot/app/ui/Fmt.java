package com.carbot.app.ui;

import android.content.Context;

import com.carbot.app.R;
import com.carbot.app.data.RoutePrefs;

import java.util.ArrayList;
import java.util.List;

/** Text formatting shared by the screens. */
public final class Fmt {
    private Fmt() { }

    public static String distance(Context c, double meters) {
        int m = (int) Math.round(meters);
        return m < 1000 ? c.getString(R.string.distance_m, m) : c.getString(R.string.distance_km, m / 1000.0);
    }

    public static String duration(Context c, double seconds) {
        int minutes = Math.max(1, Math.round((float) seconds / 60f));
        return minutes < 60
                ? c.getString(R.string.duration_min, minutes)
                : c.getString(R.string.duration_h_min, minutes / 60, minutes % 60);
    }

    public static String signedDistance(Context c, double deltaMeters) {
        return (deltaMeters < 0 ? "\u2212" : "+") + distance(c, Math.abs(deltaMeters));
    }

    public static String signedDuration(Context c, double deltaSeconds) {
        int mins = Math.round(Math.abs((float) deltaSeconds) / 60f);
        return (deltaSeconds < 0 ? "\u2212" : "+") + c.getString(R.string.duration_min, mins);
    }

    public static String letter(int index) {
        return String.valueOf((char) ('A' + index));
    }

    /** One line per enabled preference, for summaries. */
    public static List<String> prefsLines(Context c, RoutePrefs p) {
        List<String> out = new ArrayList<>();
        if (p.priority == RoutePrefs.Priority.EMERGENCY) out.add(c.getString(R.string.cb_prio_emergency));
        if (p.fewerPotholes) out.add(c.getString(R.string.cb_pref_potholes));
        if (p.avoidDanger) out.add(c.getString(R.string.cb_pref_danger));
        if (p.cameraAlerts) out.add(c.getString(R.string.cb_pref_cameras));
        return out;
    }
}
