package com.carbot.app.engine;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Downloads OpenStreetMap data from public Overpass servers (HTTPS only) and caches the answer on disk
 * for two weeks. The public servers are shared and rate limited: this is meant for a prototype.
 */
public final class OverpassSource implements OsmSource {
    private static final String[] ENDPOINTS = {
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter"
    };
    private static final int MAX_CHARS = 20_000_000;
    private static final long MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000;

    private final File cacheDir;
    private final String userAgent;

    public OverpassSource(File cacheDir, String userAgent) {
        this.cacheDir = cacheDir;
        this.userAgent = userAgent;
        cleanOldFiles();
    }

    @Override
    public OsmData load(OverpassQuery.Spec spec) throws EngineException {
        File file = new File(cacheDir, "ov_" + hash(spec.ql) + ".json.gz");
        if (file.isFile() && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS) {
            try {
                return OverpassJson.parse(readCache(file));
            } catch (IOException | EngineException e) {
                file.delete();                                              // corrupt cache: download again
            }
        }
        String body = download(spec.ql);
        OsmData data = OverpassJson.parse(body);                            // validate before caching
        writeCache(file, body);
        return data;
    }

    private String download(String ql) throws EngineException {
        EngineException last = new EngineException(EngineException.Kind.NETWORK);
        for (String endpoint : ENDPOINTS) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(endpoint).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(15_000);
                conn.setReadTimeout(75_000);
                conn.setRequestProperty("User-Agent", userAgent);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
                byte[] payload = ("data=" + URLEncoder.encode(ql, "UTF-8")).getBytes(StandardCharsets.UTF_8);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(payload);
                }
                int status = conn.getResponseCode();
                if (status != 200) {
                    last = new EngineException(EngineException.Kind.SERVER);   // 429 / 504: try the next server
                    continue;
                }
                String body = readLimited(conn.getInputStream());
                if (!body.trim().startsWith("{")) {
                    last = new EngineException(EngineException.Kind.BAD_DATA); // an HTML error page
                    continue;
                }
                return body;
            } catch (IOException e) {
                last = new EngineException(EngineException.Kind.NETWORK, e);
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        throw last;
    }

    private static String readLimited(InputStream in) throws IOException, EngineException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[16384];
            int n;
            while ((n = r.read(buf)) > 0) {
                sb.append(buf, 0, n);
                if (sb.length() > MAX_CHARS) throw new EngineException(EngineException.Kind.BAD_DATA);
            }
        }
        return sb.toString();
    }

    private String readCache(File f) throws IOException, EngineException {
        try (InputStream in = new GZIPInputStream(new FileInputStream(f))) {
            return readLimited(in);
        }
    }

    private void writeCache(File target, String body) {
        try {
            if (!cacheDir.isDirectory() && !cacheDir.mkdirs()) return;
            File tmp = new File(cacheDir, target.getName() + ".tmp");
            try (OutputStream out = new GZIPOutputStream(new FileOutputStream(tmp))) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(target)) tmp.delete();
        } catch (IOException ignored) {
            // caching is optional
        }
    }

    private void cleanOldFiles() {
        File[] files = cacheDir.listFiles();
        if (files == null) return;
        long now = System.currentTimeMillis();
        for (File f : files) {
            if (f.getName().startsWith("ov_") && now - f.lastModified() > MAX_AGE_MS) f.delete();
        }
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 10; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}
