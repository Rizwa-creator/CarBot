package com.carbot.app.engine;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Typical traffic slowdown by hour, learned from the Lahore congestion dataset
 * (tools/build_assets.py -> assets/traffic_model.json).
 *
 *   congestion(hour, weekend, weather)  : mean congestion_value of that hour in the dataset
 *   speed ratio                         : 1 - slope * congestion / speedAtZero   (least-squares fit, clamped)
 *
 * It is a typical-day profile, not live traffic. It slows main roads fully and small streets partly;
 * vehicles react differently (bikes slip through traffic, heavy vehicles do not).
 */
public final class TrafficModel {
    public static final class Conditions {
        public final int hour;
        public final boolean weekend;
        public final boolean badWeather;

        public Conditions(int hour, boolean weekend, boolean badWeather) {
            this.hour = Math.max(0, Math.min(23, hour));
            this.weekend = weekend;
            this.badWeather = badWeather;
        }

        /** Local Pakistan time for the given instant. Weather is unknown, so "clear" is assumed. */
        public static Conditions at(long millis) {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Karachi"));
            c.setTimeInMillis(millis);
            int day = c.get(Calendar.DAY_OF_WEEK);
            return new Conditions(c.get(Calendar.HOUR_OF_DAY),
                    day == Calendar.SATURDAY || day == Calendar.SUNDAY, false);
        }
    }

    private final double[] weekday;
    private final double[] weekend;
    private final double[] weekdayBad;
    private final double[] weekendBad;
    private final double speedAtZero;
    private final double slope;
    private final double minRatio;

    public TrafficModel(double[] weekday, double[] weekend, double[] weekdayBad, double[] weekendBad,
                        double speedAtZero, double slope, double minRatio) {
        this.weekday = weekday;
        this.weekend = weekend;
        this.weekdayBad = weekdayBad;
        this.weekendBad = weekendBad;
        this.speedAtZero = speedAtZero;
        this.slope = slope;
        this.minRatio = minRatio;
    }

    /** No traffic effect at all (used when the profile file is missing). */
    public static TrafficModel neutral() {
        double[] zero = new double[24];
        return new TrafficModel(zero, zero, zero, zero, 75, 0, 1);
    }

    public static TrafficModel fromJson(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONObject h = root.getJSONObject("hourlyCongestion");
        return new TrafficModel(hours(h.getJSONArray("weekday")), hours(h.getJSONArray("weekend")),
                hours(h.getJSONArray("weekdayBadWeather")), hours(h.getJSONArray("weekendBadWeather")),
                root.getDouble("speedAtZeroCongestionKmh"), root.getDouble("speedLossPerCongestionKmh"),
                root.optDouble("minSpeedRatio", 0.45));
    }

    private static double[] hours(JSONArray a) throws JSONException {
        if (a.length() != 24) throw new JSONException("expected 24 hourly values");
        double[] out = new double[24];
        for (int i = 0; i < 24; i++) {
            out[i] = a.getDouble(i);
            if (!(out[i] >= 0 && out[i] <= 1.5)) throw new JSONException("congestion out of range");
        }
        return out;
    }

    public double congestion(Conditions c) {
        double[] t = c.weekend ? (c.badWeather ? weekendBad : weekend) : (c.badWeather ? weekdayBad : weekday);
        return t[c.hour];
    }

    /** Fraction of free-flow speed left at this congestion (1 = free flow). */
    public double speedRatio(double congestion) {
        if (slope <= 0 || speedAtZero <= 0) return 1.0;
        double r = (speedAtZero - slope * congestion) / speedAtZero;
        return Math.max(minRatio, Math.min(1.0, r));
    }

    /** Speed ratio per road class for one vehicle (index = RoadClass ordinal). */
    public double[] classRatios(Conditions c, double vehicleExponent) {
        double r = speedRatio(congestion(c));
        RoadClass[] all = RoadClass.values();
        double[] out = new double[all.length];
        for (int i = 0; i < all.length; i++) {
            double eff = 1.0 - all[i].trafficWeight * (1.0 - r);
            out[i] = Math.pow(eff, vehicleExponent);
        }
        return out;
    }
}
