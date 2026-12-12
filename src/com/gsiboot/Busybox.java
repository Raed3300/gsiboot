package com.gsiboot;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.security.MessageDigest;

/**
 * Downloads a static ARM64 BusyBox and installs it at {@code $STAGE/busybox}.
 *
 * The GSI scripts need more applets than toybox provides (losetup, nsenter,
 * mke2fs, unxz, …). A manager install already supplies one; this makes the
 * same feature set work with temporary root, without bundling a GPL binary in
 * the APK.
 */
final class Busybox {
    static final String STAGE_PATH = Root.STAGE + "/busybox";
    static final String URL =
            "https://github.com/ricklou2/busybox-static/releases/download/2026-11-29/busybox-android-arm64";
    static final String SHA256 =
            "af52ad07b6a8a4d839bfc230fda20f7278af76eb583e98fd5f053db09dfc3e75";
    private static final String CACHE_NAME = "busybox-android-arm64";
    private static final long LOG_STEP = 8L << 20;

    private Busybox() {}

    static boolean present() {
        return Root.run("[ -x " + STAGE_PATH + " ] && echo yes").contains("yes");
    }

    /** True when the staged copy or any manager/system BusyBox is available. */
    static boolean available() {
        if (present()) return true;
        return Root.run("bb=$(command -v busybox 2>/dev/null); "
                + "[ -n \"$bb\" ] || [ -x " + Root.BB + " ] && echo yes").contains("yes");
    }

    /** Makes sure a usable BusyBox exists; downloads and verifies the staged copy when needed. */
    static boolean ensure(Context c, Root.Log log) throws Exception {
        return install(c, log, false);
    }

    /**
     * Downloads and installs the staged copy.
     *
     * @param force install even when an existing manager BusyBox is usable.
     */
    static boolean install(Context c, Root.Log log, boolean force) throws Exception {
        if (!force && available()) return true;
        if (!Root.available()) {
            log.line("BusyBox needs root; enable KernelSU or temporary root first");
            return false;
        }

        File cached = new File(c.getCacheDir(), CACHE_NAME);
        if (!cached.isFile() || !SHA256.equals(sha256(cached))) {
            log.line("downloading BusyBox (ARM64 static)…");
            File part = new File(c.getCacheDir(), CACHE_NAME + ".part");
            download(URL, part, log);
            String digest = sha256(part);
            if (!SHA256.equals(digest)) {
                part.delete();
                throw new IOException("BusyBox checksum mismatch (got " + digest + ")");
            }
            if (cached.exists() && !cached.delete()) throw new IOException("cannot replace cached BusyBox");
            if (!part.renameTo(cached)) throw new IOException("cannot store BusyBox");
        }

        log.line("installing BusyBox…");
        Root.run("mkdir -p " + Root.STAGE);
        try (InputStream in = new FileInputStream(cached)) {
            Root.pipeTo(in, STAGE_PATH);
        }
        Root.run("chmod 755 " + STAGE_PATH);
        if (!present()) {
            log.line("BusyBox installation failed");
            return false;
        }
        log.line("BusyBox ready: " + Root.run(STAGE_PATH + " --list | wc -l") + " applets");
        return true;
    }

    private static void download(String address, File destination, Root.Log log) throws IOException {
        HttpURLConnection c = Net.open(address);
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(destination)) {
            long total = c.getContentLengthLong(), done = 0, next = LOG_STEP;
            byte[] buffer = new byte[1 << 16];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                done += n;
                if (done >= next) {
                    next = done + LOG_STEP;
                    log.line(total > 0
                            ? "  BusyBox " + (done >> 20) + " / " + (total >> 20) + " MB"
                            : "  BusyBox " + (done >> 20) + " MB");
                }
            }
        } finally {
            c.disconnect();
        }
    }

    static String sha256(File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            int n;
            while ((n = in.read(buffer)) > 0) md.update(buffer, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
