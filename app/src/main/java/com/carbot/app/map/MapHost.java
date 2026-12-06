package com.carbot.app.map;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.UiSettings;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.JointType;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;
import com.google.android.gms.maps.model.RoundCap;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * One place for everything that talks to Google Maps.
 * <p>
 * The Google map is created asynchronously, so every call is queued until the map is ready.
 * The MapView lifecycle (start / resume / pause / stop / destroy) is forwarded automatically.
 */
public final class MapHost implements DefaultLifecycleObserver, OnMapReadyCallback {
    private static final String TAG = "MapHost";
    private static final float MIN_ZOOM = 4f;
    private static final float MAX_ZOOM = 19f;

    private final MapView view;
    private final GeoPoint startCenter;
    private final float startZoom;
    private final List<Consumer<GoogleMap>> pending = new ArrayList<>();
    private final List<Runnable> routeItems = new ArrayList<>();

    private GoogleMap map;
    private boolean wantMyLocation;
    private int routeGeneration;               // bumped by clearRoute() so late, queued route items are dropped

    public MapHost(@NonNull AppCompatActivity activity, @NonNull MapView view,
                   @NonNull GeoPoint center, float zoom, @Nullable Bundle savedState) {
        this.view = view;
        this.startCenter = center;
        this.startZoom = zoom;
        view.onCreate(savedState);
        view.getMapAsync(this);
        activity.getLifecycle().addObserver(this);
    }

    public MapView view() { return view; }

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onMapReady(@NonNull GoogleMap googleMap) {
        map = googleMap;
        UiSettings ui = googleMap.getUiSettings();
        ui.setZoomControlsEnabled(false);          // CarBot has its own controls
        ui.setMyLocationButtonEnabled(false);      // ... and its own "locate me" button
        ui.setCompassEnabled(false);
        ui.setMapToolbarEnabled(false);
        ui.setTiltGesturesEnabled(false);
        googleMap.setMinZoomPreference(MIN_ZOOM);
        googleMap.setMaxZoomPreference(MAX_ZOOM);
        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(startCenter.toLatLng(), startZoom));
        googleMap.setOnMarkerClickListener(marker -> {
            Object tag = marker.getTag();
            if (tag instanceof Runnable) {         // our own markers: run their action, no info bubble
                ((Runnable) tag).run();
                return true;
            }
            return false;                          // plain markers: default behaviour (shows the title)
        });
        applyMyLocation();
        List<Consumer<GoogleMap>> todo = new ArrayList<>(pending);
        pending.clear();
        for (Consumer<GoogleMap> action : todo) action.accept(googleMap);
    }

    @Override
    public void onStart(@NonNull LifecycleOwner owner) { view.onStart(); }

    @Override
    public void onResume(@NonNull LifecycleOwner owner) {
        view.onResume();
        applyMyLocation();
    }

    @Override
    public void onPause(@NonNull LifecycleOwner owner) {
        setBlueDot(false);                         // no location tracking while the app is in the background
        view.onPause();
    }

    @Override
    public void onStop(@NonNull LifecycleOwner owner) { view.onStop(); }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        pending.clear();
        routeItems.clear();
        view.onDestroy();
    }

    // ------------------------------------------------------------------ camera and "you are here"

    /** Shows or hides the blue "you are here" dot (the caller must already hold the location permission). */
    public void setMyLocationEnabled(boolean enabled) {
        wantMyLocation = enabled;
        applyMyLocation();
    }

    private void applyMyLocation() {
        setBlueDot(wantMyLocation);
    }

    private void setBlueDot(boolean on) {
        if (map == null) return;
        try {
            map.setMyLocationEnabled(on);
        } catch (SecurityException e) {
            Log.w(TAG, "Location permission missing, blue dot not shown");
        }
    }

    /** Smoothly centres the map on a point. */
    public void moveTo(@NonNull GeoPoint point, float zoom) {
        run(g -> {
            g.setPadding(0, 0, 0, 0);
            g.animateCamera(CameraUpdateFactory.newLatLngZoom(point.toLatLng(), zoom));
        });
    }

    /**
     * Zooms so all points are visible inside the part of the map that is not covered
     * by the header (topCover) or the route cards (bottomCover). Values are in pixels.
     */
    public void fit(@NonNull List<GeoPoint> points, int topCover, int bottomCover, int padding) {
        if (points.isEmpty()) return;
        run(g -> {
            LatLngBounds.Builder b = new LatLngBounds.Builder();
            for (GeoPoint p : points) b.include(p.toLatLng());
            g.setPadding(0, Math.max(0, topCover), 0, Math.max(0, bottomCover));
            try {
                g.animateCamera(CameraUpdateFactory.newLatLngBounds(b.build(), padding));
            } catch (IllegalStateException notLaidOutYet) {
                int w = Math.max(1, view.getWidth());
                int h = Math.max(1, view.getHeight() - Math.max(0, topCover) - Math.max(0, bottomCover));
                g.moveCamera(CameraUpdateFactory.newLatLngBounds(b.build(), w, h, padding));
            }
        });
    }

    // ------------------------------------------------------------------ route drawing

    /** Draws one route line. Route items are removed together with {@link #clearRoute()}. */
    public void addRouteLine(@NonNull List<GeoPoint> points, int color, float widthPx, int alpha, boolean onTop) {
        final int gen = routeGeneration;
        run(g -> {
            if (gen != routeGeneration) return;
            List<LatLng> line = new ArrayList<>(points.size());
            for (GeoPoint p : points) line.add(p.toLatLng());
            int argb = (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
            Polyline pl = g.addPolyline(new PolylineOptions()
                    .addAll(line)
                    .color(argb)
                    .width(widthPx)
                    .zIndex(onTop ? 2f : 1f)
                    .startCap(new RoundCap())
                    .endCap(new RoundCap())
                    .jointType(JointType.ROUND)
                    .geodesic(false));
            routeItems.add(pl::remove);
        });
    }

    /** A route marker (start / end pin, or the A/B/C tag). Removed by {@link #clearRoute()}. */
    public void addRouteMarker(@NonNull GeoPoint point, @Nullable String title, @Nullable Bitmap icon,
                               float anchorX, float anchorY, @Nullable Runnable onClick) {
        final int gen = routeGeneration;
        run(g -> {
            if (gen == routeGeneration) routeItems.add(placeMarker(g, point, title, icon, anchorX, anchorY, onClick, 3f));
        });
    }

    /** Removes only the route lines and markers; the map and the blue dot stay. */
    public void clearRoute() {
        for (Runnable remove : routeItems) remove.run();
        routeItems.clear();
        routeGeneration++;                         // route items still waiting for the map must not appear later
    }

    // ------------------------------------------------------------------ markers for other features

    /** A free-standing marker (for example a hazard report). Call the returned Runnable to remove it. */
    @NonNull
    public Runnable addMarker(@NonNull GeoPoint point, @Nullable String title, @Nullable Bitmap icon,
                              float anchorX, float anchorY, @Nullable Runnable onClick) {
        final Runnable[] remover = {null};
        final boolean[] cancelled = {false};
        run(g -> {
            if (!cancelled[0]) remover[0] = placeMarker(g, point, title, icon, anchorX, anchorY, onClick, 5f);
        });
        return () -> {
            cancelled[0] = true;
            if (remover[0] != null) remover[0].run();
        };
    }

    // ------------------------------------------------------------------ internals

    private static Runnable placeMarker(GoogleMap g, GeoPoint point, @Nullable String title, @Nullable Bitmap icon,
                                        float ax, float ay, @Nullable Runnable onClick, float z) {
        MarkerOptions o = new MarkerOptions()
                .position(point.toLatLng())
                .anchor(ax, ay)
                .zIndex(z);
        if (title != null) o.title(title);
        BitmapDescriptor d = icon != null
                ? BitmapDescriptorFactory.fromBitmap(icon)
                : BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE);
        o.icon(d);
        Marker m = g.addMarker(o);
        if (m == null) return () -> { };
        if (onClick != null) m.setTag(onClick);
        return m::remove;
    }

    /** Runs the action now if the map is ready, otherwise as soon as it is. */
    private void run(Consumer<GoogleMap> action) {
        if (map != null) action.accept(map);
        else pending.add(action);
    }
}
