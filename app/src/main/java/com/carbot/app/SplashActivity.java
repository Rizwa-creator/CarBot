package com.carbot.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_MS = 2400;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean timerDone;   // animation time is over
    private boolean visible;     // screen is in the foreground

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_splash);

        View logo = findViewById(R.id.logoGroup);
        TextView name = findViewById(R.id.tvName);
        UiUtils.gradientText(name);

        float dp = getResources().getDisplayMetrics().density;

        // start state: logo invisible, text invisible (flash se bachne ke liye)
        logo.setAlpha(0f);
        name.setAlpha(0f);
        name.setTranslationX(-30 * dp);

        logo.post(() -> {
            View parent = (View) logo.getParent();

            // logo ko screen ke beech mein rakho
            float centerX = parent.getWidth() / 2f - (logo.getLeft() + logo.getWidth() / 2f);
            logo.setTranslationX(centerX);
            logo.setScaleX(1.2f);
            logo.setScaleY(1.2f);

            // 1) logo beech mein bada hokar pop in hota hai
            logo.animate().alpha(1f).scaleX(2f).scaleY(2f)
                    .setDuration(600)
                    .setInterpolator(new OvershootInterpolator(1.5f))
                    .withEndAction(() -> {
                        // 2) logo chhota hokar left aata hai
                        logo.animate().translationX(0f).scaleX(1f).scaleY(1f)
                                .setStartDelay(300).setDuration(700)
                                .setInterpolator(new DecelerateInterpolator())
                                .start();

                        // 3) text right side mein slide hokar fade in hota hai
                        name.animate().alpha(1f).translationX(0f)
                                .setStartDelay(450).setDuration(600)
                                .setInterpolator(new DecelerateInterpolator())
                                .start();
                    })
                    .start();
        });

        handler.postDelayed(() -> {
            timerDone = true;
            if (visible) goNext();
        }, SPLASH_MS);
    }

    // If the user leaves the app during the splash, we wait and move on when they come back
    // (starting an activity from the background is blocked on Android 10+).
    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        if (timerDone) goNext();
    }

    @Override
    protected void onStop() {
        visible = false;
        super.onStop();
    }

    private void goNext() {
        if (isFinishing()) return;
        boolean loggedIn = new SessionManager(this).isLoggedIn();
        startActivity(new Intent(this, loggedIn ? MainActivity.class : LoginActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}