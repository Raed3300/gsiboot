package com.gsiboot;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Lightweight metadata for system images. The files live under root-only
 * {@code /data/local/tmp}, so the facts are remembered when they are known
 * (download/import) and can be detected again on demand.
 */
final class ImageMeta {
    private static final String PREFS = "gsiboot";
    private static final String KEY = "imageMeta";

    private ImageMeta() {}

    static void store(Context c, String name, String fs, long size, boolean sparse) {
        if (name == null || name.isEmpty()) return;
        try {
            JSONObject all = all(c);
            JSONObject o = new JSONObject();
            o.put("fs", fs == null ? "" : fs);
            o.put("size", size);
            o.put("sparse", sparse);
            all.put(name, o);
            prefs(c).edit().putString(KEY, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static void rename(Context c, String from, String to) {
        if (from == null || to == null || from.isEmpty() || to.isEmpty()) return;
        try {
            JSONObject all = all(c);
            if (all.has(from)) {
                all.put(to, all.get(from));
                all.remove(from);
                prefs(c).edit().putString(KEY, all.toString()).apply();
            }
        } catch (Exception ignored) {
        }
    }

    static void remove(Context c, String name) {
        try {
            JSONObject all = all(c);
            all.remove(name);
            prefs(c).edit().putString(KEY, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static String describe(Context c, String name, String fallbackSize) {
        if (name == null || name.isEmpty()) return "";
        try {
            JSONObject o = all(c).optJSONObject(name);
            if (o == null) return fallbackSize == null ? "" : "size " + fallbackSize;
            String fs = o.optString("fs", "");
            long size = o.optLong("size", 0);
            boolean sparse = o.optBoolean("sparse", false);
            StringBuilder sb = new StringBuilder();
            if (!fs.isEmpty()) sb.append(fs.toUpperCase(Locale.US));
            if (size > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(Names.humanBytes(size));
            }
            if (sparse) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append("sparse");
            }
            return sb.length() == 0 ? (fallbackSize == null ? "" : "size " + fallbackSize) : sb.toString();
        } catch (Exception e) {
            return fallbackSize == null ? "" : "size " + fallbackSize;
        }
    }

    static String fs(Context c, String name) {
        try {
            JSONObject o = all(c).optJSONObject(name);
            return o == null ? "" : o.optString("fs", "");
        } catch (Exception e) {
            return "";
        }
    }

    /** Detects ext4/EROFS by reading the first 2 KB through root. Empty when unknown. */
    static String detect(String path) {
        String hex = Root.run("dd if='" + path + "' bs=1 count=2048 2>/dev/null | od -An -tx1 -v 2>/dev/null");
        if (hex == null) return "";
        String[] tokens = hex.trim().split("\\s+");
        int[] bytes = new int[tokens.length];
        int n = 0;
        for (String t : tokens) {
            if (t.isEmpty()) continue;
            try {
                bytes[n++] = Integer.parseInt(t, 16);
            } catch (NumberFormatException ignored) {
            }
        }
        if (n > 1081 && bytes[1080] == 0x53 && bytes[1081] == 0xEF) return "ext4";
        if (n > 1027 && bytes[1024] == 0xE2 && bytes[1025] == 0xE1
                && bytes[1026] == 0xF5 && bytes[1027] == 0xE0) return "erofs";
        return "";
    }

    private static JSONObject all(Context c) {
        try {
            return new JSONObject(prefs(c).getString(KEY, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
