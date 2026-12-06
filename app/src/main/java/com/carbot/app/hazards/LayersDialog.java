package com.carbot.app.hazards;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.appcompat.widget.SwitchCompat;

import com.carbot.app.R;
import com.carbot.app.ui.Kit;

import java.util.LinkedHashMap;
import java.util.Map;

/** "Layers and filters" (sitemap 3.1): choose which hazard kinds are drawn on the Home map. */
public final class LayersDialog {
    private final Activity activity;
    private final HazardFilters filters;
    private final Runnable onApplied;

    private final Map<HazardCategory, SwitchCompat> switches = new LinkedHashMap<>();
    private SwitchCompat markersSwitch;

    public LayersDialog(Activity activity, HazardFilters filters, Runnable onApplied) {
        this.activity = activity;
        this.filters = filters;
        this.onApplied = onApplied;
    }

    public void show() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        Dialog d = new Dialog(activity);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Kit.rounded(activity, Kit.color(activity, R.color.cb_bg), 24,
                Kit.color(activity, R.color.cb_divider), 1));
        int pad = Kit.dp(activity, 20);
        root.setPadding(pad, Kit.dp(activity, 16), pad, pad);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Kit.text(activity, activity.getString(R.string.cbx_layers_title), 24, R.color.cb_text, true);
        ViewCompat.setAccessibilityHeading(title, true);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Kit.text(activity, "\u2715", 20, R.color.cb_text, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(activity.getString(R.string.cb_cd_close));
        close.setClickable(true);
        close.setFocusable(true);
        close.setOnClickListener(v -> d.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(Kit.dp(activity, 48), Kit.dp(activity, 48)));
        root.addView(header);

        root.addView(Kit.text(activity, activity.getString(R.string.cbx_layers_sub), 14, R.color.cb_muted, false),
                Kit.matchWrap(activity, 2));

        for (HazardCategory c : HazardCategory.values()) {
            SwitchCompat sw = row(root, activity.getString(c.label), filters.isEnabled(c), 8);
            switches.put(c, sw);
        }
        markersSwitch = row(root, activity.getString(R.string.cbx_layers_markers), filters.markersOn(), 14);

        root.addView(Kit.text(activity, activity.getString(R.string.cbx_layers_outdated), 14, R.color.cb_muted, false),
                Kit.matchWrap(activity, 12));

        TextView apply = Kit.primaryButton(activity, activity.getString(R.string.cbx_layers_apply));
        apply.setOnClickListener(v -> {
            for (Map.Entry<HazardCategory, SwitchCompat> e : switches.entrySet()) {
                filters.setEnabled(e.getKey(), e.getValue().isChecked());
            }
            filters.setMarkersOn(markersSwitch.isChecked());
            d.dismiss();
            if (onApplied != null) onApplied.run();
        });
        root.addView(apply, Kit.matchWrap(activity, 14));

        TextView reset = Kit.secondaryButton(activity, activity.getString(R.string.cbx_layers_reset));
        reset.setOnClickListener(v -> {
            for (SwitchCompat s : switches.values()) s.setChecked(true);
            markersSwitch.setChecked(true);
        });
        root.addView(reset, Kit.matchWrap(activity, 10));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(root);
        d.setContentView(scroll);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.92),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** One labelled switch row inside a rounded card; the whole row is the touch target (min 56dp). */
    private SwitchCompat row(LinearLayout parent, String label, boolean checked, int topDp) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Kit.dp(activity, 56));
        row.setBackground(Kit.rounded(activity, Kit.color(activity, R.color.cb_card_item), 14, 0, 0));
        row.setPadding(Kit.dp(activity, 16), 0, Kit.dp(activity, 12), 0);
        row.setClickable(true);
        row.setFocusable(true);

        TextView t = Kit.text(activity, label, 16, R.color.cb_text, true);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        SwitchCompat sw = new SwitchCompat(activity);
        sw.setChecked(checked);
        sw.setContentDescription(label);
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setOnClickListener(v -> sw.toggle());

        parent.addView(row, Kit.matchWrap(activity, topDp));
        return sw;
    }
}
