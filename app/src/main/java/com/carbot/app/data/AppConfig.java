package com.carbot.app.data;

public final class AppConfig {
    /**
     * DEVELOPMENT ONLY. When there is no real hazard data (assets/hazards.json is empty),
     * generate clearly labelled SAMPLE reports along the routes so the screens can be demonstrated.
     * Set to false before showing the app to real users.
     */
    public static final boolean USE_SAMPLE_REPORTS = true;

    private AppConfig() { }
}
