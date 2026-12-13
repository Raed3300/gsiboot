package com.gsiboot;

import android.content.Context;

import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Builds a shareable diagnostics report and zip. */
final class Diagnostics {
    private Diagnostics() {}

    static String shareText(Context c, String activity) {
        return report(c) + "\n\n--- activity log ---\n" + activity;
    }

    static void writeZip(Context c, OutputStream out, String activity) throws Exception {
        ZipOutputStream zip = new ZipOutputStream(out);
        put(zip, "report.txt", report(c));
        put(zip, "activity.log", activity == null ? "" : activity);
        put(zip, "config.txt", config(c));
        zip.finish();
    }

    private static String report(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("GsiBoot diagnostics\n");
        sb.append("version: ").append(version(c)).append('\n');
        sb.append("android: ").append(android.os.Build.VERSION.RELEASE)
                .append(" (SDK ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
        sb.append("device: ").append(android.os.Build.MANUFACTURER).append(' ')
                .append(android.os.Build.MODEL).append('\n');
        sb.append("kernel: ").append(TempRoot.kernelRelease()).append('\n');
        sb.append("kernel profile: ").append(TempRoot.hasProfile(c) ? "bundled" : "missing").append('\n');
        sb.append("root method: ").append(Root.method()).append('\n');
        sb.append("root backend: ").append(Root.backend()).append('\n');
        sb.append("root available: ").append(Root.available()).append('\n');
        sb.append("temporary socket: ").append(Root.tempRootAlive() ? "alive" : "not running").append('\n');
        sb.append("busybox: ").append(Busybox.available() ? "available" : "missing").append('\n');
        sb.append("selinux: ").append(Root.run("getenforce")).append('\n');
        sb.append("images: ").append(Root.run("ls -l " + Root.STAGE + "/images 2>/dev/null")).append('\n');
        sb.append("userdata: ").append(Root.run("ls -l " + Root.STAGE + "/userdata 2>/dev/null")).append('\n');
        sb.append("storage:\n").append(Root.run("df -h " + Root.STAGE + " 2>/dev/null")).append('\n');
        sb.append("last switch log:\n").append(Root.run("tail -n 80 " + Root.STAGE + "/switch.log 2>/dev/null")).append('\n');
        return sb.toString();
    }

    private static String config(Context c) {
        StringBuilder sb = new StringBuilder();
        Map<String, ?> all = c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE).getAll();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String key = e.getKey();
            if (key.startsWith("imageMeta")) continue;
            sb.append(key).append(" = ").append(String.valueOf(e.getValue())).append('\n');
        }
        return sb.toString();
    }

    static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "unknown";
        }
    }

    private static void put(ZipOutputStream zip, String name, String body) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(body.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    static String jsonSummary(Context c) {
        JSONObject o = new JSONObject();
        try {
            o.put("version", version(c));
            o.put("kernel", TempRoot.kernelRelease());
            o.put("root", Root.backend());
        } catch (Exception ignored) {
        }
        return o.toString();
    }
}
