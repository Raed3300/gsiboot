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
        final boolean enabled;

        Source(String name, String url, String file) { this(name, url, file, true); }

        Source(String name, String url, String file, boolean enabled) {
            this.name = name;
            this.url = url;
            this.file = file;
            this.enabled = enabled;
        }

        boolean builtin() { return url != null && url.equals(DEFAULT_URL); }
        String detail() {
            if (file != null) return "local JSON";
            return url == null ? "" : url;
        }
    }

    static final class Entry {
        final String id, name, version, android, format, source;
        final String url;
        final List<String> urls;
        final String sha256, date, variant, arch, notes;
        final long size;

        Entry(String id, String name, String version, String android, String url, List<String> urls,
              String format, String source, String sha256, long size, String date, String variant,
              String arch, String notes) {
            this.id = id;
            this.name = name;
            this.version = version;
            this.android = android;
            this.url = url;
            this.urls = urls == null || urls.isEmpty()
                    ? java.util.Collections.singletonList(url) : urls;
            this.format = format;
            this.source = source;
            this.sha256 = sha256 == null ? "" : sha256;
            this.size = size;
            this.date = date == null ? "" : date;
            this.variant = variant == null ? "" : variant;
            this.arch = arch == null ? "" : arch;
            this.notes = notes == null ? "" : notes;
        }

        String label() {
            String base = version == null || version.isEmpty() ? name : name + " " + version;
            return variant.isEmpty() ? base : base + " · " + variant;
        }

        boolean verified() { return sha256.matches("[0-9a-f]{64}"); }

        boolean matches(String query) {
            if (query == null || query.trim().isEmpty()) return true;
            String q = query.trim().toLowerCase(Locale.US);
            String hay = (name + " " + version + " " + android + " " + variant + " " + arch + " "
                    + source + " " + notes + " " + format).toLowerCase(Locale.US);
            return hay.contains(q);
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("name", name);
                o.put("version", version);
                o.put("android", android);
                o.put("format", format);
                o.put("source", source);
                o.put("url", url);
                o.put("urls", new JSONArray(urls));
                o.put("sha256", sha256);
                o.put("size", size);
                o.put("date", date);
                o.put("variant", variant);
                o.put("arch", arch);
                o.put("notes", notes);
            } catch (Exception ignored) {
            }
            return o;
        }

        static Entry fromJson(JSONObject o) {
            List<String> urls = new ArrayList<>();
            JSONArray array = o.optJSONArray("urls");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    String u = array.optString(i, "");
                    if (!u.isEmpty()) urls.add(u);
                }
            }
            String url = o.optString("url", urls.isEmpty() ? "" : urls.get(0));
            if (urls.isEmpty() && !url.isEmpty()) urls.add(url);
            return new Entry(o.optString("id", ""), o.optString("name", ""), o.optString("version", ""),
                    o.optString("android", ""), url, urls, o.optString("format", "raw"),
                    o.optString("source", ""), o.optString("sha256", ""), o.optLong("size", 0),
                    o.optString("date", ""), o.optString("variant", ""), o.optString("arch", ""),
                    o.optString("notes", ""));
        }
    }

    static List<Source> list(Context c) {
        List<Source> out = new ArrayList<>();
        out.add(new Source(DEFAULT_NAME, DEFAULT_URL, null, true));
        try {
            JSONArray stored = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < stored.length(); i++) {
                JSONObject o = stored.getJSONObject(i);
                String url = o.optString("url", "");
                String file = o.optString("file", "");
                if (url.equals(DEFAULT_URL)) continue;
                out.add(new Source(o.optString("name", "Custom"), url.isEmpty() ? null : url,
                        file.isEmpty() ? null : file, o.optBoolean("enabled", true)));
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
                o.put("enabled", s.enabled);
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
        String name = fallbackName == null || fallbackName.trim().isEmpty() ? "Custom" : fallbackName.trim();
        try {
            parse(new Source(name, null, null), json);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage() == null ? "invalid sources.json" : e.getMessage(), e);
        }
        try {
            Object root = new JSONTokener(json).nextValue();
            if (root instanceof JSONObject) {
                String declared = ((JSONObject) root).optString("name", "");
                if (!declared.isEmpty()) name = declared;
            }
        } catch (Exception ignored) {
        }
        String file = Names.clean(name) + "-" + System.currentTimeMillis() + ".json";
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
        Source removed = all.remove(index);
        deleteCache(c, removed);
        save(c, all);
    }

    static void setEnabled(Context c, int index, boolean enabled) {
        List<Source> all = list(c);
        if (index <= 0 || index >= all.size()) return;
        Source s = all.get(index);
        all.set(index, new Source(s.name, s.url, s.file, enabled));
        save(c, all);
    }

    static void rename(Context c, int index, String name) {
        List<Source> all = list(c);
        if (index <= 0 || index >= all.size() || name == null || name.trim().isEmpty()) return;
        Source s = all.get(index);
        all.set(index, new Source(name.trim(), s.url, s.file, s.enabled));
        save(c, all);
    }

    /** Fetches and parses a source, using ETag/Last-Modified and the last good copy as fallbacks. */
    static List<Entry> fetch(Context c, Source source) throws Exception {
        if (source.file != null) {
            return parse(source, readFile(new File(new File(c.getFilesDir(), DIR), source.file)));
        }
        if (source.url == null) throw new IOException("source has no URL or file");

        Exception failure = null;
        try {
            JSONObject meta = readMeta(c, source);
            Net.Text response = Net.readTextConditional(source.url,
                    meta.optString("etag", ""), meta.optString("modified", ""));
            if (response.notModified) {
                String cached = readCache(c, source);
                if (cached != null) return parse(source, cached);
            } else if (response.body != null) {
                List<Entry> parsed = parse(source, response.body);
                writeCache(c, source, response.body, response.etag, response.lastModified);
                return parsed;
            }
        } catch (Exception network) {
            failure = network;
        }

        String cached = readCache(c, source);
        if (cached != null) {
            try {
                return parse(source, cached);
            } catch (Exception malformed) {
                failure = malformed;
            }
        }
        if (source.builtin()) {
            try (InputStream in = c.getAssets().open("sources.json")) {
                return parse(source, readAll(in));
            } catch (Exception ignored) {
            }
        }
        throw failure != null ? failure : new IOException("source is empty");
    }

    /** Validates a URL before it is added and returns the number of usable entries. */
    static int countUrl(String url) throws Exception {
        List<Entry> entries = parse(new Source("preview", url, null), Net.readText(url));
        if (entries.isEmpty()) throw new IOException("the source contains no images");
        return entries.size();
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
            List<String> urls = new ArrayList<>();
            JSONArray list = o.optJSONArray("urls");
            if (list != null) {
                for (int u = 0; u < list.length(); u++) {
                    String value = list.optString(u, "").trim();
                    if (!value.isEmpty()) urls.add(value);
                }
            }
            String url = o.optString("url", urls.isEmpty() ? "" : urls.get(0)).trim();
            String name = o.optString("name", "").trim();
            if (url.isEmpty() || name.isEmpty()) continue;
            if (urls.isEmpty()) urls.add(url);
            String version = o.optString("version", "").trim();
            String id = o.optString("id", Names.slug(name, version));
            String android = o.optString("android", "").trim();
            String format = Names.format(url, o.optString("format", ""));
            out.add(new Entry(id, name, version, android, url, urls, format, source.name,
                    o.optString("sha256", "").trim().toLowerCase(Locale.US), o.optLong("size", 0),
                    o.optString("date", "").trim(), o.optString("variant", "").trim(),
                    o.optString("arch", "").trim(), o.optString("notes", "").trim()));
        }
        return out;
    }

    private static File cacheFile(Context c, Source source) throws IOException {
        File dir = new File(c.getFilesDir(), DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        String key = source.file != null ? source.file : String.valueOf(source.url == null ? "" : source.url.hashCode());
        return new File(dir, "cache-" + Names.clean(key) + ".json");
    }

    private static File metaFile(File cache) {
        return new File(cache.getParentFile(), cache.getName() + ".meta");
    }

    private static void writeCache(Context c, Source source, String json, String etag, String modified) {
        try {
            File file = cacheFile(c, source);
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            }
            JSONObject meta = new JSONObject();
            if (etag != null) meta.put("etag", etag);
            if (modified != null) meta.put("modified", modified);
            try (FileOutputStream out = new FileOutputStream(metaFile(file))) {
                out.write(meta.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    private static JSONObject readMeta(Context c, Source source) {
        try {
            File file = metaFile(cacheFile(c, source));
            if (!file.isFile()) return new JSONObject();
            return new JSONObject(readFile(file));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static String readCache(Context c, Source source) {
        try {
            File file = cacheFile(c, source);
            return file.isFile() ? readFile(file) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void deleteCache(Context c, Source source) {
        try {
            File file = cacheFile(c, source);
            if (file.isFile()) file.delete();
            File meta = metaFile(file);
            if (meta.isFile()) meta.delete();
        } catch (Exception ignored) {
        }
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
}
