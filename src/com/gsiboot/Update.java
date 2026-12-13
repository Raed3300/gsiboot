package com.gsiboot;

import android.content.Context;

import org.json.JSONObject;

import java.util.Locale;

/** GitHub release update check (no auto-download; the APK is installed by the user). */
final class Update {
    private static final String API =
            "https://api.github.com/repos/Raed3300/gsiboot/releases/latest";
    private static final String RELEASES = "https://github.com/Raed3300/gsiboot/releases";

    private Update() {}

    static String latest() throws Exception {
        JSONObject o = new JSONObject(Net.readText(API));
        String tag = o.optString("tag_name", "");
        if (tag.isEmpty()) throw new Exception("the latest release has no tag");
        return tag;
    }

    static String check(Context c) throws Exception {
        String latest = latest();
        String current = Diagnostics.version(c);
        if (newer(latest, current)) {
            return "Update available: " + latest + " (you have " + current + ").\n\n" + RELEASES;
        }
        return "GsiBoot is up to date (" + current + ").";
    }

    static boolean newer(String latest, String current) {
        String a = latest.replaceAll("[^0-9.]", "");
        String b = current == null ? "" : current.replaceAll("[^0-9.]", "");
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int yi = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (xi != yi) return xi > yi;
        }
        return false;
    }

    static String releasesUrl() {
        return RELEASES;
    }
}
