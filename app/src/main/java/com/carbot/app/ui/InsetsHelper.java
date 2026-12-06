package com.carbot.app.ui;

import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/** Adds the status bar / navigation bar / keyboard height to a view's own padding. */
public final class InsetsHelper {
    private InsetsHelper() { }

    public static void pad(View v, boolean top, boolean bottom, boolean ime) {
        final int l = v.getPaddingLeft();
        final int t = v.getPaddingTop();
        final int r = v.getPaddingRight();
        final int b = v.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            int imeBottom = ime ? insets.getInsets(WindowInsetsCompat.Type.ime()).bottom : 0;
            view.setPadding(l, top ? t + bars.top : t, r,
                    bottom ? b + Math.max(bars.bottom, imeBottom) : b);
            return insets;                                          // not consumed: siblings get it too
        });
        ViewCompat.requestApplyInsets(v);
    }
}
