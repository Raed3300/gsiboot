package com.gsiboot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Parse and format the guest root allowlist (uid package expiry). */
final class GuestRoot {
    private GuestRoot() {}

    static final String ALLOW = "/data/local/tmp/gsiboot-rootd.allow";
    static final String AUDIT = "/data/local/tmp/gsiboot-rootd.audit";
    static final String REQUESTS = "/data/local/tmp/gsiboot-rootd.requests";
    static final String DENIALS = "/data/local/tmp/gsiboot-rootd.denials";

    static final long FOREVER = 0L;

    static final class Grant {
        int uid;
        String pkg = "";
        long expires;

        boolean active(long now) {
            return expires == FOREVER || expires > now;
        }
    }

    static final class Request {
        long time;
        int uid;
        int pid;
    }

    static Grant parseLine(String line, long now) {
        if (line == null) return null;
        String[] f = line.trim().split("\\s+");
        if (f.length == 0 || f[0].isEmpty()) return null;
        Grant g = new Grant();
        try { g.uid = Integer.parseInt(f[0]); } catch (Exception e) { return null; }
        g.pkg = f.length > 1 ? f[1].replaceAll("[^A-Za-z0-9._-]", "") : "";
        if (f.length > 2) {
            try { g.expires = Long.parseLong(f[2]); } catch (Exception ignored) { g.expires = FOREVER; }
        }
        return g;
    }

    static List<Grant> parseAllow(String text, long now) {
        List<Grant> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\\r?\\n")) {
            Grant g = parseLine(line, now);
            if (g != null) out.add(g);
        }
        return out;
    }

    static String line(int uid, String pkg, long expires) {
        String safe = pkg == null ? "" : pkg.replaceAll("[^A-Za-z0-9._-]", "");
        return uid + " " + safe + " " + Math.max(0L, expires);
    }

    static long expiryFor(String label, long now) {
        if (label == null) return FOREVER;
        switch (label.trim()) {
            case "1 hour": return now + 3600L;
            case "24 hours": return now + 86400L;
            case "7 days": return now + 7L * 86400L;
            case "30 days": return now + 30L * 86400L;
            default: return FOREVER;
        }
    }

    static String expiryLabel(long expires, long now) {
        if (expires == FOREVER) return "Forever";
        if (expires <= now) return "Expired";
        long left = expires - now;
        SimpleDateFormat fmt = new SimpleDateFormat("MMM d HH:mm", Locale.US);
        if (left <= 86400L) return String.format(Locale.US, "%dh %02dm", left / 3600, (left % 3600) / 60);
        return fmt.format(new Date(expires * 1000L));
    }

    static List<Request> parseRequests(String text) {
        List<Request> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\\r?\\n")) {
            String[] f = line.trim().split("\\s+");
            if (f.length < 2) continue;
            try {
                Request r = new Request();
                r.time = Long.parseLong(f[0]);
                r.uid = Integer.parseInt(f[1]);
                r.pid = f.length > 2 ? Integer.parseInt(f[2]) : 0;
                out.add(r);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** Keeps only the recent denial/rejection lines from rootd.log. */
    static List<String> parseDenials(String log) {
        List<String> out = new ArrayList<>();
        if (log == null) return out;
        for (String line : log.split("\\r?\\n")) {
            if (line.contains("rejected peer") || line.startsWith("DENY") || line.contains("denied")) {
                if (!line.trim().isEmpty()) out.add(line.trim());
            }
        }
        return out;
    }

    /** Drops every request from uid (used after approving a prompt). */
    static String removeRequestsUid(String text, int uid) {
        StringBuilder sb = new StringBuilder();
        if (text == null) return "";
        for (String line : text.split("\\r?\\n")) {
            if (line.trim().isEmpty()) continue;
            Request r = parseRequestLine(line);
            if (r != null && r.uid == uid) continue;
            sb.append(line.trim()).append('\n');
        }
        return sb.toString();
    }

    /** Drops one request line (used when denying a prompt). */
    static String removeRequest(String text, long time, int uid, int pid) {
        StringBuilder sb = new StringBuilder();
        if (text == null) return "";
        for (String line : text.split("\\r?\\n")) {
            if (line.trim().isEmpty()) continue;
            Request r = parseRequestLine(line);
            if (r != null && r.time == time && r.uid == uid && r.pid == pid) continue;
            sb.append(line.trim()).append('\n');
        }
        return sb.toString();
    }

    private static Request parseRequestLine(String line) {
        String[] f = line.trim().split("\\s+");
        if (f.length < 2) return null;
        try {
            Request r = new Request();
            r.time = Long.parseLong(f[0]);
            r.uid = Integer.parseInt(f[1]);
            r.pid = f.length > 2 ? Integer.parseInt(f[2]) : 0;
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    static List<String> parseAudit(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\\r?\\n")) {
            if (!line.trim().isEmpty()) out.add(line.trim());
        }
        return out;
    }

    /** Replaces/inserts the line for uid and drops duplicates. */
    static String putGrant(String current, Grant g) {
        StringBuilder sb = new StringBuilder();
        boolean placed = false;
        for (String line : (current == null ? "" : current).split("\\r?\\n")) {
            Grant old = parseLine(line, 0);
            if (old == null) continue;
            if (old.uid == g.uid) {
                if (!placed) { sb.append(line(g.uid, g.pkg, g.expires)).append('\n'); placed = true; }
            } else sb.append(line.trim()).append('\n');
        }
        if (!placed) sb.append(line(g.uid, g.pkg, g.expires)).append('\n');
        return sb.toString();
    }

    static String removeGrant(String current, int uid) {
        StringBuilder sb = new StringBuilder();
        for (String line : (current == null ? "" : current).split("\\r?\\n")) {
            Grant old = parseLine(line, 0);
            if (old == null || old.uid == uid) continue;
            sb.append(line.trim()).append('\n');
        }
        return sb.toString();
    }
}
