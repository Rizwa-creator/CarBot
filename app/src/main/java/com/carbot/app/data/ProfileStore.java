package com.carbot.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.carbot.app.vehicle.VehicleSpec;

/** Vehicle choice and route preferences, in app-private storage (backup is disabled in the manifest). */
public final class ProfileStore {
    private final Context app;
    private final SharedPreferences vehicle;
    private final SharedPreferences prefs;

    public ProfileStore(Context context) {
        app = context.getApplicationContext();
        vehicle = app.getSharedPreferences("carbot_vehicle", Context.MODE_PRIVATE);
        prefs = app.getSharedPreferences("carbot_route_prefs", Context.MODE_PRIVATE);
        // earlier versions stored a name and registration number: delete them, they are no longer used
        if (vehicle.contains("name") || vehicle.contains("plate")) {
            vehicle.edit().remove("name").remove("plate").apply();
        }
    }

    public VehicleProfile loadVehicle() {
        VehicleType t = VehicleType.fromName(vehicle.getString("type", null), VehicleType.CAR);
        String brand = vehicle.getString("brand", null);
        String model = vehicle.getString("model", null);
        VehicleSpec spec = brand == null || model == null ? null
                : VehicleCatalogStore.get(app).find(t.kind, brand, model);       // re-checked against the list
        return new VehicleProfile(t, spec, vehicle.getBoolean("configured", false));
    }

    public void saveVehicle(VehicleProfile p) {
        SharedPreferences.Editor e = vehicle.edit()
                .putString("type", p.type.name())
                .putBoolean("configured", p.configured);
        if (p.spec == null) e.remove("brand").remove("model");
        else e.putString("brand", p.spec.brand).putString("model", p.spec.model);
        e.apply();
    }

    public RoutePrefs loadRoutePrefs() {
        RoutePrefs.Priority pr;
        try {
            pr = RoutePrefs.Priority.valueOf(prefs.getString("priority", "STANDARD"));
        } catch (IllegalArgumentException e) {
            pr = RoutePrefs.Priority.STANDARD;
        }
        return new RoutePrefs(prefs.getBoolean("potholes", false), prefs.getBoolean("cameras", false),
                prefs.getBoolean("danger", false), pr);
    }

    public void saveRoutePrefs(RoutePrefs p) {
        prefs.edit()
                .putBoolean("potholes", p.fewerPotholes)
                .putBoolean("cameras", p.cameraAlerts)
                .putBoolean("danger", p.avoidDanger)
                .putString("priority", p.priority.name())
                .apply();
    }
}
