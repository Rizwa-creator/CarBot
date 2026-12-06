package com.carbot.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import com.google.android.gms.maps.model.LatLng;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * Driving route from the Google Routes API (computeRoutes).
 * Blocking call: always run it on a background thread.
 */
public final class RouteClient {

    private static final String ENDPOINT = "https://routes.googleapis.com/directions/v2:computeRoutes";

    public record Route(List<LatLng> points, int meters, int seconds) {}

    private RouteClient() {}

    /** Returns null when Google has no driving route between the two points. */
    public static Route fetch(Context context, LatLng from, LatLng to) throws IOException, JSONException {
        JSONObject body = new JSONObject()
                .put("origin", waypoint(from))
                .put("destination", waypoint(to))
                .put("travelMode", "DRIVE")
                .put("units", "METRIC")
                .put("languageCode", "en-US");

        HttpURLConnection c = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(10_000);
            c.setReadTimeout(15_000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("X-Goog-Api-Key", BuildConfig.MAPS_API_KEY);
            c.setRequestProperty("X-Goog-FieldMask",
                    "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline");
            // Needed when the API key is restricted to "Android apps" in Google Cloud.
            c.setRequestProperty("X-Android-Package", context.getPackageName());
            String cert = signingCertSha1(context);
            if (cert != null) c.setRequestProperty("X-Android-Cert", cert);

            try (OutputStream out = c.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int code = c.getResponseCode();
            String response = readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("Routes API HTTP " + code + ": " + response);
            }

            JSONArray routes = new JSONObject(response).optJSONArray("routes");
            if (routes == null || routes.length() == 0) return null;
            JSONObject r = routes.getJSONObject(0);

            int meters = r.optInt("distanceMeters", 0);
            String duration = r.optString("duration", "0s");               // e.g. "1234s"
            int seconds = (int) Math.round(Double.parseDouble(duration.replace("s", "")));
            String encoded = r.getJSONObject("polyline").getString("encodedPolyline");
            return new Route(decodePolyline(encoded), meters, seconds);
        } finally {
            c.disconnect();
        }
    }

    private static JSONObject waypoint(LatLng p) throws JSONException {
        return new JSONObject().put("location", new JSONObject().put("latLng",
                new JSONObject().put("latitude", p.latitude).put("longitude", p.longitude)));
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }

    /** Standard Google "encoded polyline" (precision 1e5) decoder. */
    static List<LatLng> decodePolyline(String s) {
        List<LatLng> out = new ArrayList<>();
        int i = 0, lat = 0, lng = 0;
        while (i < s.length()) {
            int b, shift = 0, result = 0;
            do {
                b = s.charAt(i++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20 && i < s.length());
            lat += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);

            shift = 0;
            result = 0;
            do {
                b = s.charAt(i++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20 && i < s.length());
            lng += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);

            out.add(new LatLng(lat / 1e5, lng / 1e5));
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private static String signingCertSha1(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo pi = pm.getPackageInfo(context.getPackageName(),
                        PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo si = pi.signingInfo;
                sigs = si == null ? null : si.getApkContentsSigners();
            } else {
                sigs = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
            }
            if (sigs == null || sigs.length == 0) return null;
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder();
            for (byte x : digest) sb.append(String.format("%02X", x));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
