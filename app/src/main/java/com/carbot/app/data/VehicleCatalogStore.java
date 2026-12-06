package com.carbot.app.data;

import android.content.Context;
import android.util.Log;

import com.carbot.app.vehicle.VehicleCatalog;

import java.io.IOException;

/** Loads assets/vehicles.csv once. A missing or broken file gives an empty list, never a crash. */
public final class VehicleCatalogStore {
    private static VehicleCatalog cache;

    private VehicleCatalogStore() { }

    public static synchronized VehicleCatalog get(Context context) {
        if (cache == null) {
            try {
                cache = VehicleCatalog.parse(AssetText.read(context.getApplicationContext(), "vehicles.csv"));
            } catch (IOException e) {
                Log.w("VehicleCatalog", "vehicles.csv could not be read");
                cache = VehicleCatalog.parse("");
            }
        }
        return cache;
    }
}
