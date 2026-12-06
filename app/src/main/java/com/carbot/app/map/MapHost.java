package com.carbot.app.map;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import org.osmdroid.api.IMapController;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider;
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay;

import java.util.ArrayList;
import java.util.List;

/**
 * OpenStreetMap (osmdroid) MapHost replacing Google Maps.
 * 100% free, no API keys, no billing required.
 */
public final class MapHost implements DefaultLifecycleObserver {

    private final MapView view;
    private final IMapController controller;
    private final List<Runnable> routeItems = new ArrayList<>();
    private MyLocationNewOverlay myLocationOverlay;

    public MapHost(@NonNull AppCompatActivity activity, @NonNull MapView view,
                   @NonNull GeoPoint center, float zoom, @Nullable Bundle savedState) {
        this.view = view;
        Configuration.getInstance().load(activity, activity.getSharedPreferences("osmdroid", Context.MODE_PRIVATE));
        Configuration.getInstance().setUserAgentValue(activity.getPackageName());

        view.setTileSource(TileSourceFactory.MAPNIK);
        view.setMultiTouchControls(true);
        controller = view.getController();
        controller.setZoom(zoom);
        controller.setCenter(new org.osmdroid.util.GeoPoint(center.getLatitude(), center.getLongitude()));

        activity.getLifecycle().addObserver(this);
    }

    public MapView view() { return view; }

    @Override
    public void onResume(@NonNull LifecycleOwner owner) {
        view.onResume();
    }

    @Override
    public void onPause(@NonNull LifecycleOwner owner) {
        view.onPause();
    }

    public void setMyLocationEnabled(boolean enabled) {
        if (enabled) {
            if (myLocationOverlay == null) {
                myLocationOverlay = new MyLocationNewOverlay(new GpsMyLocationProvider(view.getContext()), view);
                myLocationOverlay.enableMyLocation();
                view.getOverlays().add(myLocationOverlay);
            }
        } else if (myLocationOverlay != null) {
            myLocationOverlay.disableMyLocation();
            view.getOverlays().remove(myLocationOverlay);
            myLocationOverlay = null;
        }
        view.invalidate();
    }

    public void moveTo(@NonNull GeoPoint point, float zoom) {
        controller.setZoom(zoom);
        controller.animateTo(new org.osmdroid.util.GeoPoint(point.getLatitude(), point.getLongitude()));
    }

    public void fit(@NonNull List<GeoPoint> points, int topCover, int bottomCover, int padding) {
        if (points.isEmpty()) return;
        List<org.osmdroid.util.GeoPoint> osmPoints = new ArrayList<>();
        for (GeoPoint p : points) {
            osmPoints.add(new org.osmdroid.util.GeoPoint(p.getLatitude(), p.getLongitude()));
        }
        try {
            BoundingBox box = BoundingBox.fromGeoPoints(osmPoints);
            view.zoomToBoundingBox(box, true, padding);
        } catch (Exception ignored) {
            controller.setCenter(new org.osmdroid.util.GeoPoint(points.get(0).getLatitude(), points.get(0).getLongitude()));
        }
    }

    public void addRouteLine(@NonNull List<GeoPoint> points, int color, float widthPx, int alpha, boolean onTop) {
        Polyline pl = new Polyline();
        List<org.osmdroid.util.GeoPoint> list = new ArrayList<>();
        for (GeoPoint p : points) {
            list.add(new org.osmdroid.util.GeoPoint(p.getLatitude(), p.getLongitude()));
        }
        pl.setPoints(list);
        int argb = (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
        pl.getOutlinePaint().setColor(argb);
        pl.getOutlinePaint().setStrokeWidth(widthPx);
        view.getOverlays().add(pl);
        routeItems.add(() -> view.getOverlays().remove(pl));
        view.invalidate();
    }

    public void addRouteMarker(@NonNull GeoPoint point, @Nullable String title, @Nullable Bitmap icon,
                               float anchorX, float anchorY, @Nullable Runnable onClick) {
        Marker m = new Marker(view);
        m.setPosition(new org.osmdroid.util.GeoPoint(point.getLatitude(), point.getLongitude()));
        if (title != null) m.setTitle(title);
        if (icon != null) {
            m.setIcon(new BitmapDrawable(view.getResources(), icon));
        }
        m.setAnchor(anchorX, anchorY);
        if (onClick != null) {
            m.setOnMarkerClickListener((marker, mapView) -> {
                onClick.run();
                return true;
            });
        }
        view.getOverlays().add(m);
        routeItems.add(() -> view.getOverlays().remove(m));
        view.invalidate();
    }

    public void clearRoute() {
        for (Runnable r : routeItems) r.run();
        routeItems.clear();
        view.invalidate();
    }

    @NonNull
    public Runnable addMarker(@NonNull GeoPoint point, @Nullable String title, @Nullable Bitmap icon,
                              float anchorX, float anchorY, @Nullable Runnable onClick) {
        Marker m = new Marker(view);
        m.setPosition(new org.osmdroid.util.GeoPoint(point.getLatitude(), point.getLongitude()));
        if (title != null) m.setTitle(title);
        if (icon != null) {
            m.setIcon(new BitmapDrawable(view.getResources(), icon));
        }
        m.setAnchor(anchorX, anchorY);
        if (onClick != null) {
            m.setOnMarkerClickListener((marker, mapView) -> {
                onClick.run();
                return true;
            });
        }
        view.getOverlays().add(m);
        view.invalidate();
        return () -> {
            view.getOverlays().remove(m);
            view.invalidate();
        };
    }
}
