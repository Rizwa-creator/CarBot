package com.carbot.app.data;

import android.content.Context;
import android.content.SharedPreferences;

/** Small on-device switches from the "Alerts and privacy" screen. */
public final class AppSettings {
    private static final String PREF = "carbot_settings";
    private static final String K_ROAD_ALERTS = "road_alerts";
    private static final String K_VOICE = "voice_alerts";

    private final SharedPreferences sp;

    public AppSettings(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public boolean roadAlerts() { return sp.getBoolean(K_ROAD_ALERTS, true); }

    public void setRoadAlerts(boolean on) { sp.edit().putBoolean(K_ROAD_ALERTS, on).apply(); }

    public boolean voiceAlerts() { return sp.getBoolean(K_VOICE, false); }

    public void setVoiceAlerts(boolean on) { sp.edit().putBoolean(K_VOICE, on).apply(); }
}
