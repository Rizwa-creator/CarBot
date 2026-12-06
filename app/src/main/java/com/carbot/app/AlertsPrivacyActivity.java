package com.carbot.app;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.carbot.app.data.AppSettings;
import com.carbot.app.ui.InsetsHelper;
import com.carbot.app.ui.Kit;

/** "Alerts and privacy" (sitemap 5.2): permission status, notification and voice switches, how location is used. */
public class AlertsPrivacyActivity extends AppCompatActivity {
    private AppSettings settings;
    private TextView tvLocationStatus;
    private TextView tvNotifStatus;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        settings = new AppSettings(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Kit.color(this, R.color.cb_bg));
        InsetsHelper.pad(root, true, true, false);
        root.addView(Kit.topBar(this, R.string.cbx_alerts_bar, this::finish));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Kit.dp(this, 20);
        col.setPadding(pad, Kit.dp(this, 8), pad, pad);

        TextView title = Kit.text(this, getString(R.string.cbx_alerts_title), 26, R.color.cb_text, true);
        ViewCompat.setAccessibilityHeading(title, true);
        col.addView(title);

        // location
        LinearLayout loc = Kit.card(this);
        loc.addView(Kit.text(this, getString(R.string.cbx_alerts_location), 18, R.color.cb_text, true));
        tvLocationStatus = Kit.text(this, "", 16, R.color.cb_text, false);
        loc.addView(tvLocationStatus, Kit.matchWrap(this, 8));
        loc.addView(Kit.text(this, getString(R.string.cbx_alerts_manage), 14, R.color.cb_muted, false),
                Kit.matchWrap(this, 4));
        TextView btnLoc = Kit.secondaryButton(this, getString(R.string.cbx_alerts_location_btn));
        btnLoc.setOnClickListener(v -> openAppSettings(false));
        loc.addView(btnLoc, Kit.matchWrap(this, 12));
        col.addView(loc, Kit.matchWrap(this, 16));

        // notifications
        LinearLayout notif = Kit.card(this);
        notif.addView(Kit.text(this, getString(R.string.cbx_alerts_notifications), 18, R.color.cb_text, true));
        tvNotifStatus = Kit.text(this, "", 16, R.color.cb_text, false);
        notif.addView(tvNotifStatus, Kit.matchWrap(this, 8));
        notif.addView(switchRow(getString(R.string.cbx_alerts_road), getString(R.string.cbx_alerts_road_desc),
                settings.roadAlerts(), settings::setRoadAlerts), Kit.matchWrap(this, 12));
        TextView btnNotif = Kit.secondaryButton(this, getString(R.string.cbx_alerts_notif_btn));
        btnNotif.setOnClickListener(v -> openAppSettings(true));
        notif.addView(btnNotif, Kit.matchWrap(this, 12));
        col.addView(notif, Kit.matchWrap(this, 16));

        // voice
        col.addView(switchRow(getString(R.string.cbx_alerts_voice), getString(R.string.cbx_alerts_voice_desc),
                settings.voiceAlerts(), settings::setVoiceAlerts), Kit.matchWrap(this, 16));

        // how location is used
        LinearLayout how = Kit.card(this);
        how.addView(Kit.text(this, getString(R.string.cbx_alerts_how), 18, R.color.cb_text, true));
        how.addView(Kit.text(this, getString(R.string.cbx_alerts_how_body), 16, R.color.cb_text, false),
                Kit.matchWrap(this, 8));
        how.addView(Kit.text(this, getString(R.string.cbx_alerts_change), 14, R.color.cb_muted, false),
                Kit.matchWrap(this, 8));
        col.addView(how, Kit.matchWrap(this, 16));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();                 // the driver may have changed a permission in system settings
    }

    private void refreshStatus() {
        boolean loc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        tvLocationStatus.setText(loc ? R.string.cbx_alerts_loc_allowed : R.string.cbx_alerts_loc_denied);
        boolean notif = NotificationManagerCompat.from(this).areNotificationsEnabled();
        tvNotifStatus.setText(notif ? R.string.cbx_alerts_notif_allowed : R.string.cbx_alerts_notif_blocked);
    }

    private interface Toggle { void set(boolean on); }

    /** A card row: title + description on the left, switch on the right (whole row is tappable). */
    private LinearLayout switchRow(String title, String desc, boolean checked, Toggle toggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Kit.dp(this, 64));
        row.setBackground(Kit.rounded(this, Kit.color(this, R.color.cb_card_item), 14,
                Kit.color(this, R.color.cb_divider), 1));
        row.setPadding(Kit.dp(this, 16), Kit.dp(this, 10), Kit.dp(this, 12), Kit.dp(this, 10));
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Kit.text(this, title, 16, R.color.cb_text, true));
        texts.addView(Kit.text(this, desc, 14, R.color.cb_muted, false), Kit.matchWrap(this, 2));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        SwitchCompat sw = new SwitchCompat(this);
        sw.setChecked(checked);
        sw.setContentDescription(title);
        sw.setOnCheckedChangeListener((b, on) -> toggle.set(on));
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    private void openAppSettings(boolean notifications) {
        Intent i = notifications
                ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null));
        try {
            startActivity(i);
        } catch (ActivityNotFoundException ignored) {
            // device without a settings screen: nothing to open
        }
    }
}
