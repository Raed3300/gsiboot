package com.gsiboot;

import java.util.Locale;

/** Small pure helpers for file names and source formats (kept separate so desktop tests can cover them). */
final class Names {
    private Names() {}

    static String clean(String name) {
        String s = name == null ? "" : name.trim();
        s = s.replaceAll("\\.\\.+", "_");
        s = s.replaceAll("[^A-Za-z0-9._-]", "_");
        s = s.replaceAll("_+", "_");
        s = s.replaceAll("^[._-]+|[._-]+$", "");
        return s;
    }

    static String slug(String name, String version) {
        String raw = (name == null ? "" : name) + "-" + (version == null ? "" : version);
        String s = raw.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("_+", "_");
        if (s.length() > 72) s = s.substring(0, 72);
        s = s.replaceAll("^[._-]+|[._-]+$", "");
        return s.isEmpty() ? "gsi" : s;
    }

    /** File extension/format implied by a download URL (used when sources.json omits it). */
    static String format(String url, String given) {
        if (given != null && !given.trim().isEmpty()) return given.trim().toLowerCase(Locale.US);
        String u = url == null ? "" : url.toLowerCase(Locale.US);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        if (u.endsWith(".tar.xz") || u.endsWith(".txz")) return "tar.xz";
        if (u.endsWith(".tar.gz") || u.endsWith(".tgz")) return "tar.gz";
        if (u.endsWith(".xz")) return "xz";
        if (u.endsWith(".7z")) return "7z";
        if (u.endsWith(".gz") || u.endsWith(".gzip")) return "gz";
        if (u.endsWith(".zip")) return "zip";
        if (u.endsWith(".tar")) return "tar";
        return "raw";
    }

    static boolean isArchive(String format) {
        if (format == null) return false;
        String f = format.toLowerCase(Locale.US);
        return f.contains("xz") || f.contains("gz") || f.contains("zip") || f.contains("tar") || f.contains("7z");
    }

    static String humanBytes(long bytes) {
        if (bytes < 0) return "unknown";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.0f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }
}
