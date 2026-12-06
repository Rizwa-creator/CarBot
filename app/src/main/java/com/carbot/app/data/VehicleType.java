package com.carbot.app.data;

import com.carbot.app.R;
import com.carbot.app.vehicle.VehicleKind;

/** The eight vehicle boxes, in the order they appear in the carousel. */
public enum VehicleType {
    BIKE(R.drawable.veh_bike, R.string.cb_v_bike, VehicleKind.BIKE),
    CAR(R.drawable.veh_car, R.string.cb_v_car, VehicleKind.CAR),
    RICKSHAW(R.drawable.veh_rickshaw, R.string.cb_v_rickshaw, VehicleKind.RICKSHAW),
    TRUCK(R.drawable.veh_truck, R.string.cb_v_truck, VehicleKind.TRUCK),
    VAN(R.drawable.veh_van, R.string.cb_v_van, VehicleKind.VAN),
    BUS(R.drawable.veh_bus, R.string.cb_v_bus, VehicleKind.BUS),
    SPORTS_BIKE(R.drawable.veh_sports_bike, R.string.cb_v_sports_bike, VehicleKind.SPORTS_BIKE),
    SPORTS_CAR(R.drawable.veh_sports_car, R.string.cb_v_sports_car, VehicleKind.SPORTS_CAR);

    public final int iconRes;
    public final int labelRes;
    public final VehicleKind kind;      // the kind used to search the vehicle list and to build route rules

    VehicleType(int iconRes, int labelRes, VehicleKind kind) {
        this.iconRes = iconRes;
        this.labelRes = labelRes;
        this.kind = kind;
    }

    public static VehicleType fromName(String name, VehicleType fallback) {
        if (name == null) return fallback;
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
