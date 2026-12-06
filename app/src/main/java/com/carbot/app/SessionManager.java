package com.carbot.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Keeps the signed-in user's basic profile on the device (name, email, photo URL). */
public class SessionManager {
    private static final String PREF = "carbot_session";
    private final SharedPreferences sp;

    public SessionManager(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public void save(String name, String email, String photoUrl) {
        sp.edit().putBoolean("logged", true).putString("name", name)
                .putString("email", email).putString("photo", photoUrl).apply();
    }

    public boolean isLoggedIn() { return sp.getBoolean("logged", false); }
    public String getName()     { return sp.getString("name", ""); }
    public String getEmail()    { return sp.getString("email", ""); }
    public String getPhoto()    { return sp.getString("photo", ""); }

    public void clear() { sp.edit().clear().apply(); }
}
