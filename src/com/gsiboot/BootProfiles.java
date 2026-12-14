package com.gsiboot;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Named boot profiles: one guest image, one userdata image and every setting needed to start it.
 *
 * <p>Profiles are a JSON array in the app preferences. They are deliberately separate from the
 * older patch profiles on the Fixes page, which only store a CSV of fix ids.</p>
 */
final class BootProfiles {
    private static final String PREFS = "gsiboot";
    private static final String KEY = "bootProfiles";

    private BootProfiles() {}

    static final class Profile {
        String name = "";
        String image = "";
        String udata = "";
        String fixes = "";
        String rootMethod = Root.METHOD_AUTO;
        boolean shareMedia;
        boolean permissive = true;
        int timeout = 300;
        int sizeGb = 16;
        long savedAt;
        long lastOk;

        Profile copy() {
            Profile p = new Profile();
            p.name = name;
            p.image = image;
            p.udata = udata;
            p.fixes = fixes;
            p.rootMethod = rootMethod;
            p.shareMedia = shareMedia;
            p.permissive = permissive;
            p.timeout = timeout;
            p.sizeGb = sizeGb;
            p.savedAt = savedAt;
            p.lastOk = lastOk;
            return p;
        }

        String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append(image.isEmpty() ? "no image" : image);
            if (!udata.isEmpty()) sb.append(" · ").append(udata);
            int n = fixes.isEmpty() ? 0 : fixes.split(",").length;
            if (n > 0) sb.append(" · ").append(n).append(n == 1 ? " fix" : " fixes");
            sb.append(permissive ? " · permissive" : " · enforcing");
            return sb.toString();
        }
    }

    static List<Profile> list(Context c) {
        return decode(prefs(c).getString(KEY, "[]"));
    }

    static Profile find(Context c, String name) {
        if (name == null) return null;
        for (Profile p : list(c)) if (name.equals(p.name)) return p;
        return null;
    }

    static void save(Context c, Profile p) {
        if (p == null || p.name == null || p.name.trim().isEmpty()) return;
        p.name = p.name.trim();
        p.savedAt = System.currentTimeMillis();
        List<Profile> all = list(c);
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).name.equals(p.name)) {
                all.set(i, p.copy());
                replaced = true;
                break;
            }
        }
        if (!replaced) all.add(p.copy());
        store(c, all);
    }

    static void remove(Context c, String name) {
        List<Profile> all = list(c);
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).name.equals(name)) all.remove(i);
        }
        store(c, all);
    }

    /** Marks the profile with the same name as the last successful boot. */
    static void markOk(Context c, String name) {
        Profile p = find(c, name);
        if (p == null) return;
        p.lastOk = System.currentTimeMillis();
        save(c, p);
    }

    /** The current settings shown by the host UI; callers fill in the image/userdata values. */
    static Profile snapshot(Context c, String name, String image, String udata, String fixes,
                            boolean shareMedia, boolean permissive, int timeout, int sizeGb,
                            String rootMethod) {
        Profile p = new Profile();
        p.name = name;
        p.image = image == null ? "" : image;
        p.udata = udata == null ? "" : udata;
        p.fixes = fixes == null ? "" : fixes;
        p.shareMedia = shareMedia;
        p.permissive = permissive;
        p.timeout = Math.max(1, timeout);
        p.sizeGb = Math.max(1, sizeGb);
        p.rootMethod = rootMethod == null ? Root.METHOD_AUTO : rootMethod;
        return p;
    }

    static List<Profile> decode(String json) {
        List<Profile> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json == null ? "[]" : json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(fromJson(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static String encode(List<Profile> all) {
        JSONArray arr = new JSONArray();
        Map<String, Profile> unique = new LinkedHashMap<>();
        for (Profile p : all) if (p != null && p.name != null) unique.put(p.name, p);
        for (Profile p : unique.values()) arr.put(toJson(p));
        return arr.toString();
    }

    static JSONObject toJson(Profile p) {
        JSONObject o = new JSONObject();
        try {
            o.put("name", p.name == null ? "" : p.name);
            o.put("image", p.image == null ? "" : p.image);
            o.put("udata", p.udata == null ? "" : p.udata);
            o.put("fixes", p.fixes == null ? "" : p.fixes);
            o.put("rootMethod", p.rootMethod == null ? Root.METHOD_AUTO : p.rootMethod);
            o.put("shareMedia", p.shareMedia);
            o.put("permissive", p.permissive);
            o.put("timeout", p.timeout);
            o.put("sizeGb", p.sizeGb);
            o.put("savedAt", p.savedAt);
            o.put("lastOk", p.lastOk);
        } catch (Exception ignored) {
        }
        return o;
    }

    static Profile fromJson(JSONObject o) {
        Profile p = new Profile();
        p.name = o.optString("name", "");
        p.image = o.optString("image", "");
        p.udata = o.optString("udata", "");
        p.fixes = o.optString("fixes", "");
        p.rootMethod = o.optString("rootMethod", Root.METHOD_AUTO);
        p.shareMedia = o.optBoolean("shareMedia", false);
        p.permissive = o.optBoolean("permissive", true);
        p.timeout = Math.max(1, o.optInt("timeout", 300));
        p.sizeGb = Math.max(1, o.optInt("sizeGb", 16));
        p.savedAt = o.optLong("savedAt", 0);
        p.lastOk = o.optLong("lastOk", 0);
        return p;
    }

    private static void store(Context c, List<Profile> all) {
        prefs(c).edit().putString(KEY, encode(all)).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
