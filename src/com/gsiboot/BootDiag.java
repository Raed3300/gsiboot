package com.gsiboot;

import java.util.ArrayList;
import java.util.List;

/**
 * Parses the boot result written by gsi_guard.sh / gsi_switch.sh / gsi_return.sh and turns a
 * failure reason into a short explanation and what to try next.
 */
final class BootDiag {
    private BootDiag() {}

    static final class Result {
        String result = "";
        String reason = "";
        String detail = "";
        String profile = "";
        long attempt;
        long time;

        boolean success() { return "success".equalsIgnoreCase(result) || "ok".equalsIgnoreCase(result); }
        boolean failed() { return "failed".equalsIgnoreCase(result); }
        boolean present() { return !result.isEmpty(); }
    }

    static Result parse(String text) {
        Result r = new Result();
        if (text == null) return r;
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim();
            String v = line.substring(eq + 1).trim();
            switch (k) {
                case "result": r.result = v; break;
                case "reason": r.reason = v; break;
                case "detail": r.detail = v; break;
                case "profile": r.profile = v; break;
                case "attempt": r.attempt = parseLong(v); break;
                case "time": r.time = parseLong(v); break;
                default: break;
            }
        }
        return r;
    }

    static String format(Result r) {
        StringBuilder sb = new StringBuilder();
        sb.append("result=").append(r.result == null ? "" : r.result).append('\n');
        sb.append("reason=").append(r.reason == null ? "" : r.reason).append('\n');
        sb.append("detail=").append(oneLine(r.detail)).append('\n');
        sb.append("profile=").append(oneLine(r.profile)).append('\n');
        sb.append("attempt=").append(r.attempt).append('\n');
        sb.append("time=").append(r.time).append('\n');
        return sb.toString();
    }

    static String resultText(String result, String reason, String detail, String profile,
                             long attempt, long time) {
        Result r = new Result();
        r.result = result == null ? "" : result;
        r.reason = reason == null ? "" : reason;
        r.detail = detail == null ? "" : detail;
        r.profile = profile == null ? "" : profile;
        r.attempt = attempt;
        r.time = time;
        return format(r);
    }

    /** One-line entry for the persistent history file. */
    static String historyLine(long time, String result, String reason, String profile, String detail) {
        return time + "|" + (result == null ? "" : result) + "|" + (reason == null ? "" : reason)
                + "|" + oneLine(profile) + "|" + oneLine(detail).replace('|', '/');
    }

    /** Parses historyLine back into a Result. */
    static Result parseHistoryLine(String line) {
        Result r = new Result();
        if (line == null) return r;
        String[] f = line.trim().split("\\|", 5);
        if (f.length < 3) return r;
        r.time = parseLong(f[0]);
        r.result = f[1];
        r.reason = f[2];
        if (f.length > 3) r.profile = f[3];
        if (f.length > 4) r.detail = f[4];
        return r;
    }

    /** Stable machine reason -> a readable English phrase (translated by L when shown). */
    static String title(String reason) {
        if (reason == null) return "Unknown";
        switch (reason) {
            case "zygote_died": return "Guest zygote died";
            case "guest_exited": return "Guest exited";
            case "boot_timeout": return "Boot timed out";
            case "overheat": return "Overheating";
            case "low_battery": return "Low battery";
            case "gesture": return "Return gesture";
            case "prepare_failed": return "Prepare failed";
            case "host_return": return "Guest returned to host";
            case "guest_up": return "Boot succeeded";
            default: return reason.replace('_', ' ');
        }
    }

    /** Practical advice for a failure reason; empty for success or unknown. */
    static String advice(String reason) {
        if (reason == null) return "";
        switch (reason) {
            case "zygote_died":
                return "The guest's zygote stopped. Check the guest zygote log and try another image, "
                        + "a clean userdata slot, or less aggressive fixes.";
            case "guest_exited":
                return "The guest launcher exited before its UI appeared. Look at switch.log and "
                        + "prepare.log; the image may be incompatible or incomplete.";
            case "boot_timeout":
                return "The guest did not show a window in time. Try a longer safety timeout, "
                        + "another image, or verify the image file.";
            case "overheat":
                return "The guest was returned to protect the phone. Let it cool down and avoid "
                        + "heavy background work or fixes that keep the CPU busy.";
            case "low_battery":
                return "The battery was too low to keep the guest running. Charge the phone and try again.";
            case "gesture":
                return "Returned by holding Power + Volume Down for 5 seconds.";
            case "prepare_failed":
                return "Mounting the guest failed before it started. Reboot the phone and check the "
                        + "storage manager for leftover or corrupt files.";
            default:
                return "";
        }
    }

    /** Builds a multi-line explanation for the Boot page / details dialog. */
    static String describe(Result r) {
        if (r == null || !r.present()) return "No boot result has been recorded yet.";
        StringBuilder sb = new StringBuilder();
        sb.append(title(r.reason.isEmpty() ? r.result : r.reason));
        if (!r.detail.isEmpty()) sb.append("\n").append(r.detail);
        String advice = advice(r.reason);
        if (!r.success() && !advice.isEmpty()) sb.append("\n\n").append(advice);
        if (!r.profile.isEmpty()) sb.append("\n\nProfile: ").append(r.profile);
        if (r.time > 0) {
            sb.append("\nTime: ").append(android.text.format.DateFormat
                    .format("MMM d, HH:mm", r.time * 1000L));
        }
        return sb.toString();
    }

    static List<String> history(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\\r?\\n")) {
            String s = line.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    static long parseLong(String s) {
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return 0L; }
    }

    private static String oneLine(String s) {
        return s == null ? "" : s.replace('\n', ' ').replace('\r', ' ').replace('=', '-');
    }
}
