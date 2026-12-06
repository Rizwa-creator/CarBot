package com.carbot.app.hazards;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.carbot.app.AlertsPrivacyActivity;
import com.carbot.app.AssistantActivity;
import com.carbot.app.R;
import com.carbot.app.ReportActivity;
import com.carbot.app.map.GeoPoint;
import com.carbot.app.map.MapHost;
import com.carbot.app.ui.Kit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Adds the Phase 4 features to the existing Home screen without touching its layout or logic:
 * a "Report" button on the map, hazard markers from Firestore, and the menu items
 * (Chat with AI, Layers and filters, Alerts and privacy). MainActivity only calls {@link #install()} once.
 */
public final class HomeExtras implements DefaultLifecycleObserver {
    private static final String TAG = "HomeExtras";

    private final AppCompatActivity activity;
    private final HazardStore store = new HazardStore();
    private final HazardFilters filters;
    private final MapHost host;
    private final List<Runnable> markerRemovers = new ArrayList<>();
    private final Map<HazardCategory, Bitmap> icons = new EnumMap<>(HazardCategory.class);

    private View mapView;
    private DrawerLayout drawer;
    private List<HazardReport> latest = new ArrayList<>();

    public HomeExtras(@NonNull AppCompatActivity activity, @NonNull MapHost host) {
        this.activity = activity;
        this.host = host;
        this.filters = new HazardFilters(activity);
    }

    /** Call once at the end of MainActivity.onCreate. Does nothing if the expected views are not found. */
    public void install() {
        mapView = activity.findViewById(R.id.map);
        drawer = activity.findViewById(R.id.drawer);
        if (mapView == null) return;
        addReportButton();
        setupMenu();
        activity.getLifecycle().addObserver(this);
    }

    @Override
    public void onResume(@NonNull LifecycleOwner owner) {
        refresh();                                   // also picks up a report just sent from ReportActivity
    }

    // ------------------------------------------------------------------ map markers

    private void refresh() {
        store.loadRecent(new HazardStore.Callback<List<HazardReport>>() {
            @Override
            public void onResult(List<HazardReport> value) {
                if (activity.isDestroyed()) return;
                latest = value;
                renderMarkers();
            }

            @Override
            public void onError(HazardStore.StoreError error) {
                Log.w(TAG, "Could not load hazard reports: " + error);   // keep whatever is already on the map
            }
        });
    }

    private void renderMarkers() {
        for (Runnable remove : markerRemovers) remove.run();
        markerRemovers.clear();
        if (!filters.markersOn()) return;
        for (HazardReport r : latest) {
            HazardCategory c = HazardCategory.fromKey(r.category);
            if (c == null || r.isResolved() || !filters.isEnabled(c)) continue;
            markerRemovers.add(host.addMarker(new GeoPoint(r.lat, r.lng), activity.getString(c.label),
                    iconFor(c), 0.5f, 0.5f,
                    () -> new HazardDetailsDialog(activity, store, filters, r, this::refresh).show()));
        }
    }

    /** Dark disc, orange ring, white letter: readable on the light map and not colour-only. */
    private Bitmap iconFor(HazardCategory c) {
        Bitmap cached = icons.get(c);
        if (cached != null) return cached;
        int size = Kit.dp(activity, 36);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float ring = Kit.dp(activity, 3);
        float cx = size / 2f;
        p.setColor(Kit.color(activity, R.color.cb_accent));
        canvas.drawCircle(cx, cx, cx, p);
        p.setColor(Kit.color(activity, R.color.cb_float_bg));
        canvas.drawCircle(cx, cx, cx - ring, p);
        p.setColor(Kit.color(activity, R.color.cb_text));
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Kit.dp(activity, 16));
        float baseline = cx - (p.ascent() + p.descent()) / 2f;
        canvas.drawText(c.initial, cx, baseline, p);
        icons.put(c, bmp);
        return bmp;
    }

    // ------------------------------------------------------------------ Report button

    private void addReportButton() {
        ViewGroup parent = (ViewGroup) mapView.getParent();
        if (!(parent instanceof FrameLayout)) return;

        LinearLayout btn = new LinearLayout(activity);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setBackgroundResource(R.drawable.cb_bg_pill);
        btn.setPadding(Kit.dp(activity, 14), 0, Kit.dp(activity, 18), 0);
        btn.setElevation(Kit.dp(activity, 4));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setContentDescription(activity.getString(R.string.cbx_report_button_cd));

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.cbx_ic_camera);
        icon.setColorFilter(Kit.color(activity, R.color.cb_accent));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        btn.addView(icon, new LinearLayout.LayoutParams(Kit.dp(activity, 20), Kit.dp(activity, 20)));

        TextView label = Kit.text(activity, activity.getString(R.string.cbx_report_button), 14, R.color.cb_on_float, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Kit.dp(activity, 8);
        btn.addView(label, lp);

        btn.setOnClickListener(v -> activity.startActivity(new Intent(activity, ReportActivity.class)));

        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Kit.dp(activity, 44), Gravity.BOTTOM | Gravity.END);
        int m = Kit.dp(activity, 12);
        fp.setMargins(m, m, m, m);
        parent.addView(btn, fp);
    }

    // ------------------------------------------------------------------ side menu

    private void setupMenu() {
        View chat = activity.findViewById(R.id.itemChat);
        if (chat != null) {
            hideComingSoonBadge(chat);
            chat.setOnClickListener(v -> {
                closeDrawer();
                activity.startActivity(new Intent(activity, AssistantActivity.class));
            });
        }

        View vehicle = activity.findViewById(R.id.itemVehicle);
        if (vehicle != null && vehicle.getParent() instanceof ViewGroup) {
            ViewGroup list = (ViewGroup) vehicle.getParent();
            list.addView(menuRow(R.drawable.cbx_ic_layers, R.string.cbx_menu_layers, v -> {
                closeDrawer();
                new LayersDialog(activity, filters, this::renderMarkers).show();
            }), list.indexOfChild(vehicle) + 1);
        }

        View theme = activity.findViewById(R.id.itemTheme);
        if (theme != null && theme.getParent() instanceof ViewGroup) {
            ViewGroup list = (ViewGroup) theme.getParent();
            list.addView(menuRow(R.drawable.cbx_ic_bell, R.string.cbx_menu_alerts, v -> {
                closeDrawer();
                activity.startActivity(new Intent(activity, AlertsPrivacyActivity.class));
            }), list.indexOfChild(theme) + 1);
        }
    }

    private void closeDrawer() {
        if (drawer != null) drawer.closeDrawer(GravityCompat.START);
    }

    /** The AI assistant now exists, so the "Coming soon" tag on its menu row goes away. */
    private void hideComingSoonBadge(View row) {
        if (!(row instanceof ViewGroup)) return;
        String soon = activity.getString(R.string.cb_coming_soon);
        ViewGroup g = (ViewGroup) row;
        for (int i = 0; i < g.getChildCount(); i++) {
            View child = g.getChildAt(i);
            if (child instanceof TextView && soon.contentEquals(((TextView) child).getText())) {
                child.setVisibility(View.GONE);
            }
        }
    }

    /** A menu row that looks like the existing ones in drawer_menu.xml. */
    private View menuRow(@DrawableRes int iconRes, @StringRes int labelRes, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Kit.dp(activity, 14), 0, Kit.dp(activity, 14), 0);
        row.setClickable(true);
        row.setFocusable(true);
        TypedValue tv = new TypedValue();
        if (activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            row.setForeground(activity.getDrawable(tv.resourceId));
        }
        row.setOnClickListener(click);

        ImageView icon = new ImageView(activity);
        icon.setImageResource(iconRes);
        icon.setColorFilter(Kit.color(activity, R.color.cb_muted));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(Kit.dp(activity, 20), Kit.dp(activity, 20)));

        TextView label = Kit.text(activity, activity.getString(labelRes), 15, R.color.cb_text, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = Kit.dp(activity, 14);
        row.addView(label, lp);

        row.setLayoutParams(Kit.lp(activity, ViewGroup.LayoutParams.MATCH_PARENT, Kit.dp(activity, 52), 4));
        return row;
    }
}
