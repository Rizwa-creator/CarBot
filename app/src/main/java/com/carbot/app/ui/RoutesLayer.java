package com.carbot.app.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.carbot.app.R;
import com.carbot.app.data.RoutePrefs;
import com.carbot.app.data.VehicleProfile;
import com.carbot.app.routing.DataState;
import com.carbot.app.routing.HazardSummary;
import com.carbot.app.routing.PlanResult;
import com.carbot.app.routing.Ranking;
import com.carbot.app.routing.RouteCandidate;
import com.carbot.app.routing.RouteSource;

import java.util.ArrayList;
import java.util.List;

/** "Choose your route" screen: header on top, the map shows through, route cards at the bottom. */
public final class RoutesLayer {
    public interface Listener {
        void onBack();

        void onChangePrefs();

        void onSelect(int index);

        void onStart();

        void onProfile(View anchor);
    }

    private static final int[] BADGE_COLORS = {0xFF64748B, 0xFFFF5C16, 0xFF9A8BB8};

    private final Activity act;
    private final Listener listener;
    private final View layer;
    private final View header;
    private final ScrollView panelScroll;
    private final View panel;
    private final View prefsSummary;
    private final LinearLayout routeList;
    private final LinearLayout prefsLines;
    private final TextView tvTitle;
    private final TextView tvSample;
    private final TextView tvSub;
    private final TextView tvHeading;
    private final TextView tvWhy;
    private final TextView tvFoot;
    private final ImageView vehIcon;

    private PlanResult plan;
    private RoutePrefs prefs = RoutePrefs.DEFAULT;
    private int selected;

    public RoutesLayer(Activity a, Listener l) {
        act = a;
        listener = l;
        layer = a.findViewById(R.id.layerRoutes);
        header = a.findViewById(R.id.routesHeader);
        panelScroll = a.findViewById(R.id.routesPanelScroll);
        panel = a.findViewById(R.id.routesPanel);
        prefsSummary = a.findViewById(R.id.prefsSummary);
        routeList = a.findViewById(R.id.routeList);
        prefsLines = a.findViewById(R.id.prefsLines);
        tvTitle = a.findViewById(R.id.tvRouteTitle);
        tvSample = a.findViewById(R.id.tvRouteSample);
        tvSub = a.findViewById(R.id.tvRouteSub);
        tvHeading = a.findViewById(R.id.tvRoutesHeading);
        tvWhy = a.findViewById(R.id.tvRoutesWhy);
        tvFoot = a.findViewById(R.id.tvRoutesFoot);
        vehIcon = a.findViewById(R.id.routesVehIcon);

        InsetsHelper.pad(header, true, false, false);
        InsetsHelper.pad(panel, false, true, false);
        a.findViewById(R.id.btnRoutesBack).setOnClickListener(v -> l.onBack());
        a.findViewById(R.id.btnRoutesProfile).setOnClickListener(l::onProfile);
        a.findViewById(R.id.btnRoutesChange).setOnClickListener(v -> l.onChangePrefs());
        a.findViewById(R.id.btnStartNav).setOnClickListener(v -> l.onStart());
    }

    public void show(PlanResult plan, VehicleProfile vehicle, RoutePrefs prefs, String fromName, String toName) {
        this.plan = plan;
        this.prefs = prefs;
        this.selected = plan.ranking.recommended;
        tvTitle.setText(act.getString(R.string.cb_route_from_to, fromName, toName));
        tvSample.setVisibility(plan.dataState == DataState.SAMPLE ? View.VISIBLE : View.GONE);
        vehIcon.setImageResource(vehicle.type.iconRes);
        String label = vehicle.modelName().isEmpty() ? act.getString(vehicle.type.labelRes) : vehicle.modelName();
        tvSub.setText(act.getString(R.string.cb_route_sub, label));
        renderPanel();
        layer.setVisibility(View.VISIBLE);
        capPanel();
    }

    /** New ranking (preferences changed): rebuild the cards and select the recommended route. */
    public void update(PlanResult plan, RoutePrefs prefs) {
        this.plan = plan;
        this.prefs = prefs;
        this.selected = plan.ranking.recommended;
        renderPanel();
        capPanel();
    }

    public void hide() {
        layer.setVisibility(View.GONE);
    }

    public boolean isShown() {
        return layer.getVisibility() == View.VISIBLE;
    }

    public View header() {
        return header;
    }

    /** Pixels of the given map view hidden by this layer's header (index 0) and bottom panel (index 1). */
    public int[] coverOver(View map) {
        int[] m = new int[2];
        int[] h = new int[2];
        int[] p = new int[2];
        map.getLocationOnScreen(m);
        header.getLocationOnScreen(h);
        panelScroll.getLocationOnScreen(p);
        int top = Math.max(0, h[1] + header.getHeight() - m[1]);
        int bottom = Math.max(0, (m[1] + map.getHeight()) - p[1]);
        return new int[]{top, bottom};
    }

    // ------------------------------------------------------------------ rendering

    private void renderPanel() {
        Ranking r = plan.ranking;
        tvHeading.setText(r.emergency ? R.string.cb_heading_emergency
                : r.hazardAware ? R.string.cb_matched : R.string.cb_heading_default);

        boolean showSummary = !prefs.isDefault();
        prefsSummary.setVisibility(showSummary ? View.VISIBLE : View.GONE);
        if (showSummary) {
            prefsLines.removeAllViews();
            int textColor = ContextCompat.getColor(act, R.color.cb_text);
            for (String line : Fmt.prefsLines(act, prefs)) prefsLines.addView(checkLine(line, textColor));
            String why = why(r);
            tvWhy.setText(why);
            tvWhy.setVisibility(why.isEmpty() ? View.GONE : View.VISIBLE);
        }

        routeList.removeAllViews();
        for (int i = 0; i < r.ordered.size(); i++) routeList.addView(buildOption(i, r.ordered.get(i)));
        styleSelection();
        tvFoot.setText(footnote());
    }

    private TextView checkLine(String text, int color) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        Drawable check = ContextCompat.getDrawable(act, R.drawable.cb_ic_check);
        if (check != null) {
            check = check.mutate();
            int s = dp(16);
            check.setBounds(0, 0, s, s);
            t.setCompoundDrawablesRelative(check, null, null, null);
            t.setCompoundDrawableTintList(ColorStateList.valueOf(color));
        }
        t.setCompoundDrawablePadding(dp(8));
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    private View buildOption(int i, RouteCandidate rc) {
        Ranking r = plan.ranking;
        View v = LayoutInflater.from(act).inflate(R.layout.item_route_option, routeList, false);

        TextView badge = v.findViewById(R.id.optBadge);
        badge.setText(Fmt.letter(i));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BADGE_COLORS[i % BADGE_COLORS.length]);
        bg.setCornerRadius(dp(12));
        badge.setBackground(bg);

        ((TextView) v.findViewById(R.id.optTitle)).setText(titleFor(i, r));
        ((TextView) v.findViewById(R.id.optDist)).setText(act.getString(R.string.cb_dist_time,
                Fmt.distance(act, rc.meters), Fmt.duration(act, rc.seconds)));
        ((TextView) v.findViewById(R.id.optSub)).setText(counts(rc));

        TextView via = v.findViewById(R.id.optVia);
        List<String> bits = new ArrayList<>();
        if (!rc.via.isEmpty()) bits.add(act.getString(R.string.cb_via, rc.via));
        if (i == r.fastest && r.ordered.size() > 1) bits.add(act.getString(R.string.cb_fastest));
        via.setText(String.join(" \u00b7 ", bits));
        via.setVisibility(bits.isEmpty() ? View.GONE : View.VISIBLE);

        TextView extra = v.findViewById(R.id.optExtra);
        if (i == r.recommended && i != 0) {
            extra.setText(act.getString(R.string.cb_extra_vs, Fmt.signedDistance(act, r.extraMeters),
                    Fmt.signedDuration(act, r.extraSeconds), Fmt.letter(0)));
            extra.setVisibility(View.VISIBLE);
        } else {
            extra.setVisibility(View.GONE);
        }
        v.setOnClickListener(x -> select(i));
        return v;
    }

    private String titleFor(int i, Ranking r) {
        if (i == 0) {
            return act.getString(r.recommended == 0 && r.hazardAware
                    ? R.string.cb_route_recommended_shortest : R.string.cb_route_shortest);
        }
        return act.getString(i == r.recommended ? R.string.cb_route_recommended : R.string.cb_route_alternative);
    }

    private String counts(RouteCandidate rc) {
        if (plan.dataState == DataState.NONE) return act.getString(R.string.cb_no_report_data);
        HazardSummary h = rc.hazards();
        List<String> parts = new ArrayList<>();
        parts.add(act.getResources().getQuantityString(R.plurals.cb_potholes, h.potholes.size(), h.potholes.size()));
        parts.add(act.getResources().getQuantityString(R.plurals.cb_areas, h.dangerZones.size(), h.dangerZones.size()));
        if (prefs.cameraAlerts) {
            parts.add(act.getResources().getQuantityString(R.plurals.cb_cameras, h.cameras.size(), h.cameras.size()));
        }
        return String.join(" \u00b7 ", parts);
    }

    private String why(Ranking r) {
        if (r.emergency) return act.getString(R.string.cb_why_emergency);
        if (!r.hazardAware) return "";
        if (r.recommended == 0) return act.getString(R.string.cb_why_same);
        String rec = Fmt.letter(r.recommended);
        String base = Fmt.letter(0);
        if (r.fewerPotholes && r.fewerDanger) return act.getString(R.string.cb_why_both, rec, base);
        if (r.fewerPotholes) return act.getString(R.string.cb_why_potholes, rec, base);
        if (r.fewerDanger) return act.getString(R.string.cb_why_danger, rec, base);
        return "";
    }

    private String footnote() {
        int data;
        switch (plan.dataState) {
            case SAMPLE: data = R.string.cb_foot_sample; break;
            case LOADED: data = R.string.cb_foot_real; break;
            default: data = R.string.cb_foot_none; break;
        }
        int engine = plan.source == RouteSource.LOCAL_ENGINE ? R.string.cb_foot_engine : R.string.cb_foot_vehicle;
        return act.getString(data) + " " + act.getString(engine);
    }

    /** Selects a route card (also called when its tag is tapped on the map). */
    public void select(int i) {
        selected = i;
        styleSelection();
        listener.onSelect(i);
    }

    private void styleSelection() {
        for (int i = 0; i < routeList.getChildCount(); i++) {
            View card = routeList.getChildAt(i);
            boolean on = i == selected;
            card.setBackgroundResource(on ? R.drawable.cb_bg_option_selected : R.drawable.cb_bg_option);
            ((ImageView) card.findViewById(R.id.optRadio))
                    .setImageResource(on ? R.drawable.cb_ic_radio_on : R.drawable.cb_ic_radio_off);
        }
    }

    /** Keeps the cards from covering more than ~60% of the screen; the rest scrolls. */
    private void capPanel() {
        layer.post(() -> {
            int screenH = layer.getHeight() > 0 ? layer.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
            int max = (int) (screenH * 0.6);
            int w = layer.getWidth() > 0 ? layer.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
            panel.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            ViewGroup.LayoutParams lp = panelScroll.getLayoutParams();
            lp.height = Math.min(panel.getMeasuredHeight(), max);
            panelScroll.setLayoutParams(lp);
        });
    }

    private int dp(int v) {
        return Math.round(v * act.getResources().getDisplayMetrics().density);
    }
}
