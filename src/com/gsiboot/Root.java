package com.gsiboot;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

/** Thin wrapper around a root shell (KernelSU's su). */
final class Root {
    static final String STAGE = "/data/local/tmp/gsiboot";
    static final String BB = "/data/adb/ksu/bin/busybox";
    static final String[] SCRIPTS = {
        "common.sh", "gsi_prepare.sh", "gsi_inner.sh", "gsi_switch.sh", "gsi_return.sh", "gsi_guard.sh", "art_tune.sh",
        "guest_helpers.sh", "guest_magisk.sh", "zygote_exec", "apexinfo", "sphalprobe", "apexfake", "svckeep", "netperm", "bpfpin", "bpf_maps.txt", "fake_services.txt", "renamesoname", "wdfeed", "libbinder_ndk_shim.so", "libgsiboot_compat.so", "probe.dex"
    };

    interface Log { void line(String s); }

    private Root() {}

    /** Runs one command as root and returns combined output. */
    static String run(String cmd) {
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String l;
                while ((l = r.readLine()) != null) sb.append(l).append('\n');
            }
            p.waitFor();
            return sb.toString().trim();
        } catch (Exception e) {
            return "ERR: " + e.getMessage();
        }
    }

    static boolean available() {
        return run("id").contains("uid=0");
    }

    /** Starts a root process whose stdin we feed (used to stream big files into /data). */
    static Process open(String cmd) throws IOException {
        return new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
    }

    /** Streams {@code in} into a root-owned file, returning root's output. */
    static String pipeTo(InputStream in, String destPath) throws Exception {
        Process p = open("cat > '" + destPath + "'");
        try (OutputStream out = p.getOutputStream()) {
            byte[] buf = new byte[1 << 20];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
        }
        p.waitFor();
        return sb.toString().trim();
    }

    /** Copies the bundled scripts and the zygote launcher into STAGE. */
    static void installScripts(Context c, Log log) throws Exception {
        run("mkdir -p " + STAGE + "/overlays");
        for (String name : SCRIPTS) {
            try (InputStream in = c.getAssets().open(name)) {
                pipeTo(in, STAGE + "/" + name);
            }
            run("chmod 755 " + STAGE + "/" + name);
            log.line("installed " + name);
        }
        // So the guest can offer a "return to host" button once it is up.
        run("cp -f '" + c.getApplicationInfo().sourceDir + "' " + STAGE + "/gsiboot.apk; chmod 644 " + STAGE + "/gsiboot.apk");
    }
}
