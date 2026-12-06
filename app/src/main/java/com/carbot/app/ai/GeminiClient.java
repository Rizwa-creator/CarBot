package com.carbot.app.ai;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.carbot.app.BuildConfig;
import com.carbot.app.util.PhotoUtil;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal Google Gemini client (REST, no extra library).
 * The key and model name come from local.properties through BuildConfig, never from the source code.
 * Callbacks always run on the main thread.
 */
public final class GeminiClient {
    private static final String TAG = "GeminiClient";
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";

    public enum Error { NOT_CONFIGURED, OFFLINE, RATE_LIMIT, BLOCKED, SERVER }

    public interface Callback {
        void onSuccess(String text);

        void onError(Error error);
    }

    /** One chat message. role is "user" or "model". */
    public static final class Turn {
        public final String role;
        public final String text;

        public Turn(String role, String text) {
            this.role = role;
            this.text = text;
        }
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private GeminiClient() { }

    public static boolean isConfigured() {
        return !BuildConfig.GEMINI_API_KEY.trim().isEmpty();
    }

    /** Continues a conversation: history + the new user message, with a system instruction. */
    public static void chat(@NonNull List<Turn> history, @NonNull String userText,
                            @NonNull String systemPrompt, @NonNull Callback cb) {
        try {
            JSONArray contents = new JSONArray();
            for (Turn t : history) contents.put(content(t.role, new JSONObject().put("text", t.text)));
            contents.put(content("user", new JSONObject().put("text", userText)));
            JSONObject body = new JSONObject()
                    .put("systemInstruction", new JSONObject()
                            .put("parts", new JSONArray().put(new JSONObject().put("text", systemPrompt))))
                    .put("contents", contents)
                    .put("generationConfig", new JSONObject()
                            .put("maxOutputTokens", 2048)
                            .put("temperature", 0.4));
            send(body, cb);
        } catch (JSONException e) {
            deliverError(cb, Error.SERVER);
        }
    }

    /** Asks which hazard category a photo shows. Answer is one word (see HazardCategory.fromAi). */
    public static void classifyHazard(@NonNull Bitmap photo, @NonNull Callback cb) {
        POOL.execute(() -> {
            try {
                String data = PhotoUtil.toBase64Jpeg(PhotoUtil.scale(photo, 640), 70);
                String prompt = "This photo was taken by a driver in Pakistan. Which ONE road hazard does it show? "
                        + "Answer with exactly one word from this list: pothole, construction, accident, "
                        + "waterlogging, dangerous_area, none. Use none if no road hazard is visible.";
                JSONArray parts = new JSONArray()
                        .put(new JSONObject().put("inlineData", new JSONObject()
                                .put("mimeType", "image/jpeg").put("data", data)))
                        .put(new JSONObject().put("text", prompt));
                JSONObject body = new JSONObject()
                        .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                        .put("generationConfig", new JSONObject()
                                .put("maxOutputTokens", 512)
                                .put("temperature", 0.0));
                call(body, cb);
            } catch (JSONException e) {
                deliverError(cb, Error.SERVER);
            }
        });
    }

    // ------------------------------------------------------------------ internals

    private static JSONObject content(String role, JSONObject part) throws JSONException {
        return new JSONObject().put("role", role).put("parts", new JSONArray().put(part));
    }

    private static void send(JSONObject body, Callback cb) {
        POOL.execute(() -> call(body, cb));
    }

    /** Runs on a worker thread. */
    private static void call(JSONObject body, Callback cb) {
        if (!isConfigured()) {
            deliverError(cb, Error.NOT_CONFIGURED);
            return;
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(BASE + BuildConfig.GEMINI_MODEL.trim() + ":generateContent");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(45_000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("x-goog-api-key", BuildConfig.GEMINI_API_KEY.trim());
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            if (code >= 400) {
                Log.w(TAG, "HTTP " + code + " " + readAll(conn.getErrorStream()));
                if (code == 429) deliverError(cb, Error.RATE_LIMIT);
                else if (code == 400 || code == 401 || code == 403) deliverError(cb, Error.NOT_CONFIGURED);
                else deliverError(cb, Error.SERVER);
                return;
            }
            String text = parseText(readAll(conn.getInputStream()));
            if (text.isEmpty()) deliverError(cb, Error.BLOCKED);
            else MAIN.post(() -> cb.onSuccess(text));
        } catch (IOException e) {
            Log.w(TAG, "Network error", e);
            deliverError(cb, Error.OFFLINE);
        } catch (JSONException e) {
            Log.w(TAG, "Bad response", e);
            deliverError(cb, Error.SERVER);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String parseText(String json) throws JSONException {
        JSONArray candidates = new JSONObject(json).optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) return "";
        JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
        if (content == null) return "";
        JSONArray parts = content.optJSONArray("parts");
        if (parts == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject p = parts.getJSONObject(i);
            if (p.optBoolean("thought", false)) continue;       // skip the model's internal reasoning
            sb.append(p.optString("text", ""));
        }
        return sb.toString().trim();
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream is = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static void deliverError(Callback cb, Error error) {
        MAIN.post(() -> cb.onError(error));
    }
}
