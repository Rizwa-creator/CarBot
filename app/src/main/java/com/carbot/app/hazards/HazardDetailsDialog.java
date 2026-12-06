package com.carbot.app.hazards;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;
import androidx.appcompat.app.AlertDialog;

import com.carbot.app.R;
import com.carbot.app.ui.Kit;
import com.carbot.app.util.Net;
import com.carbot.app.util.PhotoUtil;

import java.util.Locale;

/**
 * "Reported pothole" card that opens when a hazard marker is tapped (sitemap 3.2).
 * Shows who-knows-what: status, age, photo and two honest actions: confirm it is still there, or mark it cleared.
 */
public final class HazardDetailsDialog {
    private final Activity activity;
    private final HazardStore store;
    private final HazardFilters filters;
    private final HazardReport report;
    private final Runnable onChanged;

    private Dialog dialog;
    private TextView btnConfirm;
    private TextView btnResolve;
    private TextView tvStatusTitle;
    private TextView tvNotice;
    private boolean busy;

    public HazardDetailsDialog(Activity activity, HazardStore store, HazardFilters filters,
                               HazardReport report, Runnable onChanged) {
        this.activity = activity;
        this.store = store;
        this.filters = filters;
        this.report = report;
        this.onChanged = onChanged;
    }

    public void show() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        HazardCategory cat = HazardCategory.fromKey(report.category);
        String catName = cat == null ? report.category : activity.getString(cat.label);

        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Kit.rounded(activity, Kit.color(activity, R.color.cb_bg), 24,
                Kit.color(activity, R.color.cb_divider), 1));
        int pad = Kit.dp(activity, 20);
        root.setPadding(pad, Kit.dp(activity, 16), pad, pad);

        // header: label + close
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView kicker = Kit.text(activity, activity.getString(R.string.cbx_details_kicker), 14, R.color.cb_muted, false);
        header.addView(kicker, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Kit.text(activity, "\u2715", 20, R.color.cb_text, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(activity.getString(R.string.cb_cd_close));
        close.setClickable(true);
        close.setFocusable(true);
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(Kit.dp(activity, 48), Kit.dp(activity, 48)));
        root.addView(header);

        TextView title = Kit.text(activity,
                activity.getString(R.string.cbx_details_title, catName.toLowerCase(Locale.getDefault())),
                26, R.color.cb_text, true);
        ViewCompat.setAccessibilityHeading(title, true);
        root.addView(title, Kit.matchWrap(activity, 4));

        String place = report.address.isEmpty() ? activity.getString(R.string.cbx_details_no_address) : report.address;
        root.addView(Kit.text(activity, place, 16, R.color.cb_text, false), Kit.matchWrap(activity, 6));

        // status card
        LinearLayout status = Kit.card(activity);
        tvStatusTitle = Kit.text(activity, "", 18, R.color.cb_text, true);
        status.addView(tvStatusTitle);
        String age = DateUtils.getRelativeTimeSpanString(report.createdAt, System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS).toString();
        status.addView(Kit.text(activity, activity.getString(R.string.cbx_details_age, age), 14, R.color.cb_muted, false),
                Kit.matchWrap(activity, 6));
        status.addView(Kit.text(activity, activity.getString(R.string.cbx_details_outdated), 14, R.color.cb_muted, false),
                Kit.matchWrap(activity, 2));
        if (!report.note.isEmpty()) {
            status.addView(Kit.text(activity, activity.getString(R.string.cbx_details_note, report.note),
                    14, R.color.cb_text, false), Kit.matchWrap(activity, 8));
        }
        root.addView(status, Kit.matchWrap(activity, 14));

        // photo (loaded on demand)
        ImageView photo = new ImageView(activity);
        photo.setAdjustViewBounds(true);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setBackground(Kit.rounded(activity, Kit.color(activity, R.color.cb_card_item), 14, 0, 0));
        photo.setClipToOutline(true);
        photo.setContentDescription(activity.getString(R.string.cbx_cd_photo));
        photo.setVisibility(View.GONE);
        LinearLayout.LayoutParams pp = Kit.lp(activity, ViewGroup.LayoutParams.MATCH_PARENT,
                Kit.dp(activity, 180), 12);
        root.addView(photo, pp);
        loadPhoto(photo);

        // actions
        TextView q = Kit.text(activity, activity.getString(R.string.cbx_details_question), 18, R.color.cb_text, true);
        root.addView(q, Kit.matchWrap(activity, 18));
        root.addView(Kit.text(activity, activity.getString(R.string.cbx_details_confirm_hint), 14, R.color.cb_muted, false),
                Kit.matchWrap(activity, 4));

        btnConfirm = Kit.secondaryButton(activity, activity.getString(R.string.cbx_details_confirm));
        btnConfirm.setOnClickListener(v -> confirmStillThere());
        root.addView(btnConfirm, Kit.matchWrap(activity, 10));

        root.addView(Kit.text(activity, activity.getString(R.string.cbx_details_resolve_hint), 14, R.color.cb_muted, false),
                Kit.matchWrap(activity, 14));
        btnResolve = Kit.secondaryButton(activity, activity.getString(R.string.cbx_details_resolve));
        btnResolve.setOnClickListener(v -> askResolve());
        root.addView(btnResolve, Kit.matchWrap(activity, 10));

        tvNotice = Kit.text(activity, "", 14, R.color.cb_muted, false);
        tvNotice.setVisibility(View.GONE);
        root.addView(tvNotice, Kit.matchWrap(activity, 10));

        refreshState();

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(root);
        dialog.setContentView(scroll);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.94),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
        }
        dialog.show();
    }

    private void loadPhoto(ImageView target) {
        store.loadPhoto(report.id, new HazardStore.Callback<String>() {
            @Override
            public void onResult(String base64) {
                if (activity.isDestroyed() || dialog == null || !dialog.isShowing()) return;
                Bitmap b = PhotoUtil.fromBase64(base64);
                if (b != null) {
                    target.setImageBitmap(b);
                    target.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onError(HazardStore.StoreError error) { /* the report is still useful without its photo */ }
        });
    }

    /** Title, buttons and notice follow the report status and what this phone already did. */
    private void refreshState() {
        if (report.isResolved()) {
            tvStatusTitle.setText(R.string.cbx_status_resolved);
        } else if (report.isConfirmed()) {
            tvStatusTitle.setText(activity.getString(R.string.cbx_status_confirmed, report.confirmCount));
        } else {
            tvStatusTitle.setText(R.string.cbx_status_unconfirmed);
        }

        boolean acted = filters.hasActed(report.id);
        boolean can = !report.isResolved() && !acted && !busy;
        Kit.setEnabledLook(btnConfirm, can);
        Kit.setEnabledLook(btnResolve, can);

        if (report.isResolved()) {
            tvNotice.setText(R.string.cbx_notice_resolved);
            tvNotice.setVisibility(View.VISIBLE);
        } else if (acted) {
            tvNotice.setText(R.string.cbx_notice_acted);
            tvNotice.setVisibility(View.VISIBLE);
        } else {
            tvNotice.setVisibility(View.GONE);
        }
    }

    private void confirmStillThere() {
        if (!canAct()) return;
        busy = true;
        refreshState();
        store.confirm(report.id, new HazardStore.Callback<Boolean>() {
            @Override
            public void onResult(Boolean ok) {
                busy = false;
                filters.markActed(report.id);
                report.status = HazardReport.STATUS_CONFIRMED;
                report.confirmCount += 1;
                toast(R.string.cbx_toast_confirmed);
                finishAction();
            }

            @Override
            public void onError(HazardStore.StoreError error) { failed(error); }
        });
    }

    private void askResolve() {
        if (!canAct()) return;
        new AlertDialog.Builder(activity)
                .setTitle(R.string.cbx_resolve_title)
                .setMessage(R.string.cbx_resolve_message)
                .setNegativeButton(R.string.cb_btn_cancel, null)
                .setPositiveButton(R.string.cbx_resolve_yes, (d, which) -> resolveNow())
                .show();
    }

    private void resolveNow() {
        if (!canAct()) return;
        busy = true;
        refreshState();
        store.resolve(report.id, new HazardStore.Callback<Boolean>() {
            @Override
            public void onResult(Boolean ok) {
                busy = false;
                filters.markActed(report.id);
                report.status = HazardReport.STATUS_RESOLVED;
                toast(R.string.cbx_toast_resolved);
                finishAction();
            }

            @Override
            public void onError(HazardStore.StoreError error) { failed(error); }
        });
    }

    private boolean canAct() {
        if (busy || report.isResolved() || filters.hasActed(report.id)) return false;
        if (!Net.isOnline(activity)) {
            toast(R.string.cbx_err_offline);
            return false;
        }
        return true;
    }

    private void failed(HazardStore.StoreError error) {
        busy = false;
        toast(error == HazardStore.StoreError.OFFLINE ? R.string.cbx_err_offline
                : error == HazardStore.StoreError.DENIED ? R.string.cbx_err_denied
                : R.string.cbx_err_generic);
        if (!activity.isDestroyed() && dialog != null && dialog.isShowing()) refreshState();
    }

    private void finishAction() {
        if (activity.isDestroyed()) return;
        if (dialog != null && dialog.isShowing()) {
            refreshState();
            dialog.dismiss();
        }
        if (onChanged != null) onChanged.run();
    }

    private void toast(int res) {
        if (!activity.isDestroyed()) Toast.makeText(activity, res, Toast.LENGTH_SHORT).show();
    }
}
