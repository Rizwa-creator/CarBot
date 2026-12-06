package com.carbot.app.routing;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.os.Looper;

import com.carbot.app.data.Hazard;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Awareness alerts for known traffic cameras on the selected route. Foreground only:
 * location updates run only between start() and stop(), and the app stops them when it is paused.
 * Never used to avoid cameras; it only reminds the driver to check their speed.
 */
public final class NavigationMonitor {
    public interface Listener {
        void onCameraAhead(int metersAway);
    }

    private static final double ALERT_DISTANCE_M = 300;
    private static final double ON_ROUTE_M = 60;

    private final FusedLocationProviderClient client;
    private LocationCallback callback;
    private final Set<String> alerted = new HashSet<>();

    public NavigationMonitor(Context context) {
        client = LocationServices.getFusedLocationProviderClient(context.getApplicationContext());
    }

    /** Caller must already hold a location permission. */
    @SuppressLint("MissingPermission")
    public void start(RouteCandidate route, Listener listener) {
        stop();
        alerted.clear();
        final List<Hazard> cameras = route.hazards().cameras;
        if (cameras.isEmpty()) return;

        final Map<String, Integer> cameraIndex = new HashMap<>();
        for (Hazard h : cameras) cameraIndex.put(h.id, GeoMath.nearestIndex(h.latLon(), route.points));

        callback = new LocationCallback() {
            @Override
            public void onLocationResult(LocationResult result) {
                Location loc = result.getLastLocation();
                if (loc == null) return;
                LatLon pos = new LatLon(loc.getLatitude(), loc.getLongitude());
                if (!pos.isValid() || GeoMath.distanceToPolyline(pos, route.points) > ON_ROUTE_M) return;
                int posIndex = GeoMath.nearestIndex(pos, route.points);
                for (Hazard h : cameras) {
                    if (alerted.contains(h.id)) continue;
                    Integer camIdx = cameraIndex.get(h.id);
                    if (camIdx == null || camIdx < posIndex) continue;          // already behind us
                    double d = GeoMath.distance(pos, h.latLon());
                    if (d <= ALERT_DISTANCE_M) {
                        alerted.add(h.id);
                        listener.onCameraAhead((int) (Math.round(d / 10.0) * 10));
                    }
                }
            }
        };
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 5000L)
                .setMinUpdateDistanceMeters(10f)
                .build();
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper());
        } catch (SecurityException e) {
            callback = null;                                                    // permission was revoked
        }
    }

    public void stop() {
        if (callback != null) {
            client.removeLocationUpdates(callback);
            callback = null;
        }
    }
}
