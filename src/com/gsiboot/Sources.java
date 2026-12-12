package com.gsiboot;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** GSI catalog sources: the default gsi-sources repository plus user-supplied JSON sources. */
final class Sources {
    static final String DEFAULT_NAME = "GsiBoot official";
    static final String DEFAULT_URL =
            "https://raw.githubusercontent.com/Raed3300/gsi-sources/main/sources.json";
    private static final String PREFS = "gsiboot";
    private static final String KEY = "gsiSources";
    private static final String DIR = "gsi_sources";

    private Sources() {}

    static final class Source {
        final String name;
        final String url;   // null for an imported local file
        final String file;  // local file name under files/gsi_sources
        Source(String name, String url, String file) {
            this.name = name;
            this.url = url;
            this.file = file;
        }
    }

    static final class Entry {
        final String id, name, version, android, url, format, source;
        Entry(String id, String name, String version, String android, String url, String format, String source) {
            this.id = id;
            this.name = name;
            this.version = version;
            this.android = android;
            this.url = url;
            this.format = format;
            this.source = source;
        }
        String label() { return version == null || version.isEmpty() ? name : name + " " + version; }
    }

    static List<Source> list(Context c) {
        List<Source> out = new ArrayList<>();
        out.add(new Source(DEFAULT_NAME, DEFAULT_URL, null));
        try {
            JSONArray stored = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < stored.length(); i++) {
                JSONObject o = stored.getJSONObject(i);
                String url = o.optString("url", "");
                String file = o.optString("file", "");
                if (url.equals(DEFAULT_URL)) continue;
                out.add(new Source(o.optString("name", "Custom"), url.isEmpty() ? null : url,
                        file.isEmpty() ? null : file));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void save(Context c, List<Source> all) {
        JSONArray array = new JSONArray();
        for (int i = 1; i < all.size(); i++) {
            Source s = all.get(i);
            try {
                JSONObject o = new JSONObject();
                o.put("name", s.name);
                if (s.url != null) o.put("url", s.url);
                if (s.file != null) o.put("file", s.file);
                array.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs(c).edit().putString(KEY, array.toString()).apply();
    }

    static void addUrl(Context c, String name, String url) {
        List<Source> all = list(c);
        all.add(new Source(name == null || name.trim().isEmpty() ? "Custom" : name.trim(), url.trim(), null));
        save(c, all);
    }

    static Source importFile(Context c, Uri uri, String fallbackName) throws IOException {
        String json = readUri(c, uri);
        // Validate before saving so a bad file cannot poison the catalog.
        try {
            new JSONTokener(json).nextValue();
        } catch (Exception e) {
            throw new IOException("not valid JSON: " + e.getMessage());
        }
        String name = fallbackName == null || fallbackName.trim().isEmpty() ? "Custom" : fallbackName.trim();
        try {
            Object root = new JSONTokener(json).nextValue();
            if (root instanceof JSONObject) {
                String declared = ((JSONObject) root).optString("name", "");
                if (!declared.isEmpty()) name = declared;
            }
        } catch (Exception ignored) {
        }
        String file = clean(name) + "-" + System.currentTimeMillis() + ".json";
        File dir = new File(c.getFilesDir(), DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        try (FileOutputStream out = new FileOutputStream(new File(dir, file))) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
        List<Source> all = list(c);
        all.add(new Source(name, null, file));
        save(c, all);
        return new Source(name, null, file);
    }

    static void remove(Context c, int index) {
        List<Source> all = list(c);
        if (index <= 0 || index >= all.size()) return;
        all.remove(index);
        save(c, all);
    }

    static List<Entry> fetch(Context c, Source source) throws Exception {
        String json;
        if (source.file != null) {
            File file = new File(new File(c.getFilesDir(), DIR), source.file);
            json = readFile(file);
        } else if (source.url != null) {
            try {
                json = Net.readText(source.url);
            } catch (Exception network) {
                // The APK carries a copy of the official catalog so the page is
                // useful offline; downloads themselves still need a network.
                if (!DEFAULT_URL.equals(source.url)) throw network;
                try (InputStream in = c.getAssets().open("sources.json")) {
                    json = readAll(in);
                } catch (IOException missing) {
                    throw network;
                }
            }
        } else {
            throw new IOException("source has no URL or file");
        }
        return parse(source, json);
    }

    static List<Entry> parse(Source source, String json) throws Exception {
        Object root = new JSONTokener(json).nextValue();
        JSONArray array;
        if (root instanceof JSONArray) {
            array = (JSONArray) root;
        } else {
            JSONObject object = (JSONObject) root;
            array = object.optJSONArray("gsis");
            if (array == null) array = object.optJSONArray("items");
            if (array == null) throw new IOException("sources.json has no \"gsis\" array");
        }
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url", "");
            String name = o.optString("name", "");
            if (url.isEmpty() || name.isEmpty()) continue;
            String version = o.optString("version", "");
            String id = o.optString("id", clean(name + "-" + version));
            String android = o.optString("android", "");
            String format = inferFormat(url, o.optString("format", ""));
            out.add(new Entry(id, name, version, android, url, format, source.name));
        }
        return out;
    }

    private static String inferFormat(String url, String given) {
        if (given != null && !given.isEmpty()) return given.toLowerCase(Locale.US);
        String u = url.toLowerCase(Locale.US);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        if (u.endsWith(".xz")) return "xz";
        if (u.endsWith(".7z")) return "7z";
        if (u.endsWith(".gz") || u.endsWith(".gzip")) return "gz";
        if (u.endsWith(".zip")) return "zip";
        return "raw";
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String readUri(Context c, Uri uri) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("cannot open the selected file");
            return readAll(in);
        }
    }

    private static String readFile(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return readAll(in);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 16];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        return out.toString(StandardCharsets.UTF_8.name());
    }

    private static String clean(String name) {
        String s = name == null ? "" : name.trim().replaceAll("[^A-Za-z0-9._-]", "_");
        return s.isEmpty() ? "source" : s;
    }
}
