package com.carbot.app.data;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Reads a small text asset (size-limited). */
public final class AssetText {
    private static final int MAX_BYTES = 5_000_000;

    private AssetText() { }

    public static String read(Context context, String name) throws IOException {
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("asset too large");
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
