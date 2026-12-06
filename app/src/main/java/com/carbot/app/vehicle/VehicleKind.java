package com.carbot.app.vehicle;

/** The eight vehicle boxes shown in the app. */
public enum VehicleKind {
    BIKE, SPORTS_BIKE, CAR, SPORTS_CAR, RICKSHAW, TRUCK, VAN, BUS;

    public static VehicleKind fromName(String name) {
        if (name == null) return null;
        try {
            return valueOf(name.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
