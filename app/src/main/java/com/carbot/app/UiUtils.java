package com.carbot.app;

import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.view.View;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public final class UiUtils {
    private UiUtils() {}

    /** Edge-to-edge: adds padding for status bar, navigation bar, and keyboard. */
    public static void applyInsets(View root) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets i = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    /** Applies brand gradient (#FF5C16 -> #FC4230 @65% -> #F03352) to text. */
    public static void gradientText(TextView tv) {
        tv.post(() -> {
            float w = tv.getPaint().measureText(tv.getText().toString());
            Shader s = new LinearGradient(0, 0, w, tv.getTextSize(),
                    new int[]{0xFFFF5C16, 0xFFFC4230, 0xFFF03352},
                    new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP);
            tv.getPaint().setShader(s);
            tv.invalidate();
        });
    }
}
