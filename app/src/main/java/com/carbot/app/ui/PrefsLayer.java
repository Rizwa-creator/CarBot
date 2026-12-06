package com.carbot.app.ui;

import android.app.Activity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.carbot.app.R;
import com.carbot.app.data.RoutePrefs;

/** "Route preferences" screen (a full-screen layer inside MainActivity). */
public final class PrefsLayer {
    public interface Listener {
        void onApplied(RoutePrefs prefs);

        void onClose();

        void onProfile(View anchor);
    }

    private final Activity act;
    private final View layer;
    private final View cardPotholes;
    private final View cardDanger;
    private final View optStandard;
    private final View optEmergency;
    private final SwitchCompat swPotholes;
    private final SwitchCompat swCameras;
    private final SwitchCompat swDanger;
    private final TextView stPotholes;
    private final TextView stCameras;
    private final TextView stDanger;
    private final ImageView radioStandard;
    private final ImageView radioEmergency;
    private RoutePrefs working = RoutePrefs.DEFAULT;
    private boolean binding;

    public PrefsLayer(Activity a, Listener l) {
        act = a;
        layer = a.findViewById(R.id.layerPrefs);
        cardPotholes = a.findViewById(R.id.cardPotholes);
        cardDanger = a.findViewById(R.id.cardDanger);
        optStandard = a.findViewById(R.id.optStandard);
        optEmergency = a.findViewById(R.id.optEmergency);
        swPotholes = a.findViewById(R.id.swPotholes);
        swCameras = a.findViewById(R.id.swCameras);
        swDanger = a.findViewById(R.id.swDanger);
        stPotholes = a.findViewById(R.id.tvPotholesState);
        stCameras = a.findViewById(R.id.tvCamerasState);
        stDanger = a.findViewById(R.id.tvDangerState);
        radioStandard = a.findViewById(R.id.radioStandard);
        radioEmergency = a.findViewById(R.id.radioEmergency);

        InsetsHelper.pad(a.findViewById(R.id.prefsHeader), true, false, false);
        InsetsHelper.pad(a.findViewById(R.id.prefsFooter), false, true, false);

        swPotholes.setOnCheckedChangeListener((b, on) -> {
            if (!binding) {
                working = working.withFewerPotholes(on);
                render();
            }
        });
        swCameras.setOnCheckedChangeListener((b, on) -> {
            if (!binding) {
                working = working.withCameraAlerts(on);
                render();
            }
        });
        swDanger.setOnCheckedChangeListener((b, on) -> {
            if (!binding) {
                working = working.withAvoidDanger(on);
                render();
            }
        });
        cardPotholes.setOnClickListener(v -> swPotholes.toggle());
        a.findViewById(R.id.cardCameras).setOnClickListener(v -> swCameras.toggle());
        cardDanger.setOnClickListener(v -> swDanger.toggle());
        optStandard.setOnClickListener(v -> {
            working = working.withPriority(RoutePrefs.Priority.STANDARD);
            render();
        });
        optEmergency.setOnClickListener(v -> {
            working = working.withPriority(RoutePrefs.Priority.EMERGENCY);
            render();
        });
        a.findViewById(R.id.btnPrefsBack).setOnClickListener(v -> l.onClose());
        a.findViewById(R.id.btnPrefsProfile).setOnClickListener(l::onProfile);
        a.findViewById(R.id.btnApplyPrefs).setOnClickListener(v -> l.onApplied(working));
        a.findViewById(R.id.btnDefaultRoutes).setOnClickListener(v -> l.onApplied(RoutePrefs.DEFAULT));
    }

    public void show(RoutePrefs current) {
        working = current;
        render();
        layer.setVisibility(View.VISIBLE);
    }

    public void hide() {
        layer.setVisibility(View.GONE);
    }

    public boolean isShown() {
        return layer.getVisibility() == View.VISIBLE;
    }

    private void render() {
        binding = true;
        swPotholes.setChecked(working.fewerPotholes);
        swCameras.setChecked(working.cameraAlerts);
        swDanger.setChecked(working.avoidDanger);
        setState(stPotholes, working.fewerPotholes);
        setState(stCameras, working.cameraAlerts);
        setState(stDanger, working.avoidDanger);

        boolean standard = working.priority == RoutePrefs.Priority.STANDARD;
        optStandard.setBackgroundResource(standard ? R.drawable.cb_bg_option_selected : R.drawable.cb_bg_option);
        optEmergency.setBackgroundResource(standard ? R.drawable.cb_bg_option : R.drawable.cb_bg_option_selected);
        radioStandard.setImageResource(standard ? R.drawable.cb_ic_radio_on : R.drawable.cb_ic_radio_off);
        radioEmergency.setImageResource(standard ? R.drawable.cb_ic_radio_off : R.drawable.cb_ic_radio_on);

        // In emergency mode the shortest route always wins, so these two are visibly inactive.
        float alpha = standard ? 1f : 0.45f;
        cardPotholes.setAlpha(alpha);
        cardDanger.setAlpha(alpha);
        binding = false;
    }

    private void setState(TextView t, boolean on) {
        t.setText(on ? R.string.cb_on : R.string.cb_off);
        t.setTextColor(ContextCompat.getColor(act, on ? R.color.cb_accent : R.color.cb_muted));
    }
}
