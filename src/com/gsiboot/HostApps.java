package com.gsiboot;

import java.util.ArrayList;
import java.util.List;

/** Helpers for staging host-installed app APKs so the guest can install them at boot. */
final class HostApps {
    static final String DIR = Root.STAGE + "/hostapps";
    static final String LIST = Root.STAGE + "/hostapps.txt";
    static final String GUEST_DIR = "/data/hostapps";

    private HostApps() {}

    static final class Staged {
        String pkg = "";
        String label = "";
        int files;
    }

    /** Extracts APK paths from `pm path <pkg>` output. */
    static List<String> parsePmPath(String output) {
        List<String> out = new ArrayList<>();
        if (output == null) return out;
        for (String line : output.split("\\r?\\n")) {
            String s = line.trim();
            if (!s.startsWith("package:")) continue;
            s = s.substring("package:".length()).trim();
            if (!s.isEmpty() && out.indexOf(s) < 0) out.add(s);
        }
        return out;
    }

    static List<Staged> parseList(String text) {
        List<Staged> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\\r?\\n")) {
            String[] f = line.trim().split("\\|", -1);
            if (f.length < 3 || !f[0].matches("[A-Za-z0-9._-]+")) continue;
            try {
                Staged s = new Staged();
                s.pkg = f[0];
                s.label = f[1];
                s.files = Integer.parseInt(f[2]);
                out.add(s);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    static String listLine(String pkg, String label, int files) {
        String clean = label == null ? pkg : label.replaceAll("[|\\r\\n\\s]+", " ").trim();
        return safePkg(pkg) + "|" + (clean == null ? "" : clean) + "|" + files;
    }

    static String safePkg(String pkg) {
        return pkg == null ? "" : pkg.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    static String safeApkName(String path) {
        if (path == null) return "base.apk";
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        return name.endsWith(".apk") ? name : name + ".apk";
    }
}
