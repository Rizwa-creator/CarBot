package com.carbot.app.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.carbot.app.R;

/**
 * Small view factory used by the new screens, so they all share the same look
 * (dark surfaces, orange accent, 48dp+ touch targets) as the rest of CarBot.
 */
public final class Kit {
    /** Error surface and text colour: icon + text are always shown, never colour alone. */
    public static final int ERROR_BG = 0xFF3A1618;
    public static final int ERROR_FG = 0xFFFFB4AB;
    public static final int SUCCESS = 0xFF34C77B;
    public static final int DARK_ON_LIGHT = 0xFF08090B;

    private Kit() { }

    public static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    @ColorInt
    public static int color(Context c, @ColorRes int id) {
        return ContextCompat.getColor(c, id);
    }

    public static GradientDrawable rounded(Context c, @ColorInt int fill, int radiusDp,
                                           @ColorInt int stroke, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0) d.setStroke(dp(c, strokeDp), stroke);
        return d;
    }

    public static TextView text(Context c, CharSequence s, int sp, @ColorRes int colorRes, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color(c, colorRes));
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    /** Small upper-case section label ("CATEGORY", "LOCATION"). */
    public static TextView label(Context c, CharSequence s) {
        TextView t = text(c, s.toString().toUpperCase(java.util.Locale.getDefault()), 12, R.color.cb_muted, false);
        t.setLetterSpacing(0.08f);
        return t;
    }

    /** Full-width gradient button; 19sp bold text counts as "large text" for contrast. */
    public static TextView primaryButton(Context c, CharSequence label) {
        TextView b = text(c, label, 19, R.color.cb_on_accent, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 56));
        b.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        b.setBackgroundResource(R.drawable.bg_btn_gradient);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    public static TextView secondaryButton(Context c, CharSequence label) {
        TextView b = text(c, label, 16, R.color.cb_text, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 52));
        b.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        b.setBackground(rounded(c, color(c, R.color.cb_card_item), 14, color(c, R.color.cb_divider), 1));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** Dims a control and blocks taps (disabled state). */
    public static void setEnabledLook(View v, boolean enabled) {
        v.setEnabled(enabled);
        v.setAlpha(enabled ? 1f : 0.45f);
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rounded(c, color(c, R.color.cb_card), 16, color(c, R.color.cb_divider), 1));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static LinearLayout.LayoutParams lp(Context c, int w, int h, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(c, topDp);
        return p;
    }

    public static LinearLayout.LayoutParams matchWrap(Context c, int topDp) {
        return lp(c, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, topDp);
    }

    /** Hidden error strip. Fill it with {@link #showBanner}. */
    public static TextView errorBanner(Context c) {
        TextView t = text(c, "", 14, R.color.cb_text, false);
        t.setTextColor(ERROR_FG);
        t.setBackground(rounded(c, ERROR_BG, 12, ERROR_FG, 1));
        int p = dp(c, 12);
        t.setPadding(p, p, p, p);
        t.setVisibility(View.GONE);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return t;
    }

    public static void showBanner(TextView banner, CharSequence message) {
        banner.setText("\u26A0  " + message);
        banner.setVisibility(View.VISIBLE);
    }

    /** Top bar: rounded back button + title. */
    public static LinearLayout topBar(Activity a, @StringRes int title, Runnable onBack) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 8));

        ImageButton back = new ImageButton(a);
        back.setImageResource(R.drawable.cb_ic_arrow_back);
        back.setColorFilter(color(a, R.color.cb_text));
        back.setBackground(rounded(a, color(a, R.color.cb_card_item), 14, 0, 0));
        back.setContentDescription(a.getString(R.string.cbx_cd_back));
        back.setOnClickListener(v -> onBack.run());
        bar.addView(back, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));

        TextView t = text(a, a.getString(title), 18, R.color.cb_text, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = dp(a, 14);
        bar.addView(t, tp);
        ViewCompat.setAccessibilityHeading(t, true);
        return bar;
    }
}
