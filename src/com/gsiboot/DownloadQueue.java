package com.gsiboot;

import java.util.ArrayList;
import java.util.List;

/** Pure queue operations for the catalog download queue (stored as JSON in prefs). */
final class DownloadQueue {
    static final String KEY = "downloadQueue";
    static final String PAUSED_KEY = "downloadPaused";
    static final String WIFI_KEY = "downloadWifiOnly";

    private DownloadQueue() {}

    static String slug(Sources.Entry e) { return Names.slug(e.name, e.version); }

    static List<Sources.Entry> decode(String json) {
        List<Sources.Entry> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        try {
            org.json.JSONArray arr = new org.json.JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(Sources.Entry.fromJson(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static String encode(List<Sources.Entry> list) {
        org.json.JSONArray arr = new org.json.JSONArray();
        if (list != null) for (Sources.Entry e : list) if (e != null) arr.put(e.toJson());
        return arr.toString();
    }

    static boolean contains(List<Sources.Entry> list, String slug) {
        for (Sources.Entry e : list) if (slug(e).equals(slug)) return true;
        return false;
    }

    static boolean add(List<Sources.Entry> list, Sources.Entry entry) {
        if (entry == null || contains(list, slug(entry))) return false;
        list.add(entry);
        return true;
    }

    static boolean remove(List<Sources.Entry> list, String slug) {
        for (int i = 0; i < list.size(); i++) {
            if (slug(list.get(i)).equals(slug)) { list.remove(i); return true; }
        }
        return false;
    }

    static Sources.Entry pop(List<Sources.Entry> list) {
        if (list == null || list.isEmpty()) return null;
        return list.remove(0);
    }

    static int sizeOf(String json) {
        return decode(json).size();
    }

    static String summary(List<Sources.Entry> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(i + 1).append(". ").append(list.get(i).label());
        }
        return sb.toString();
    }
}
