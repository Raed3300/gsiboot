package com.gsiboot;

import android.content.Context;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Thin wrapper around a root shell. Prefers the temporary root daemon started
 * by the LSPrivilege handoff and falls back to a KernelSU/APatch-style {@code su}.
 */
final class Root {
    static final String STAGE = "/data/local/tmp/gsiboot";
    static final String BB = "/data/adb/ksu/bin/busybox";
    static final String TEMP_ROOT_DIR = "temp_root";
    static final String[] SCRIPTS = {
        "common.sh", "gsi_prepare.sh", "gsi_inner.sh", "gsi_switch.sh", "gsi_return.sh", "gsi_guard.sh", "art_tune.sh",
        "guest_helpers.sh", "guest_magisk.sh", "guest_rootd.sh", "gsiboot-rootd", "gsisu", "resetprop", "gsigesture", "zygote_exec", "apexinfo", "sphalprobe", "apexfake", "svckeep", "netperm", "bpfpin", "bpf_maps.txt", "fake_services.txt", "renamesoname", "wdfeed", "libbinder_ndk_shim.so", "libgsiboot_compat.so", "probe.dex"
    };

    interface Log { void line(String s); }

    static final String METHOD_AUTO = "auto", METHOD_SU = "su", METHOD_TEMP = "temp";
    static final String[] METHOD_VALUES = {METHOD_AUTO, METHOD_SU, METHOD_TEMP};
    static final String[] METHOD_LABELS = {
        "Automatic (temporary root, then su)",
        "Root manager (su): Magisk, KernelSU, APatch",
        "LSPrivilege temporary root"
    };

    private static String socketPath;
    private static String method = METHOD_AUTO;
    private static volatile boolean fellBack;
    private static boolean guest;

    private Root() {}

    /** Must run before any root command so the temp-root socket and method are known. */
    static void init(Context c) {
        guest = GuestMode.isGuest(c);
        socketPath = guest
                ? "/data/local/tmp/gsiboot-rootd.sock"
                : new File(tempDir(c), "rootd.sock").getAbsolutePath();
        method = c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE)
                .getString("rootMethod", METHOD_AUTO);
    }

    static boolean inGuest() { return guest; }

    static String method() { return method; }

    static boolean usingTemp() { return !guest && (METHOD_TEMP.equals(method) || METHOD_AUTO.equals(method)); }

    static void setMethod(Context c, String value) {
        if (METHOD_SU.equals(value) || METHOD_TEMP.equals(value) || METHOD_AUTO.equals(value)) method = value;
        else method = METHOD_AUTO;
        c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE).edit().putString("rootMethod", method).apply();
    }

    static File tempDir(Context c) {
        return new File(c.getFilesDir(), TEMP_ROOT_DIR);
    }

    static String socketPath() {
        return socketPath;
    }

    private static boolean socketPresent() {
        return socketPath != null && new File(socketPath).exists();
    }

    /** Runs one command as root and returns combined output. */
    static String run(String cmd) {
        if (socketPresent() && (guest || usingTemp())) {
            try {
                return socketExec(cmd);
            } catch (IOException ignored) {
                // Stale socket or daemon shutting down: fall through to su.
                if (!guest && !METHOD_TEMP.equals(method)) fellBack = true;
            }
        }
        if (!guest && !METHOD_SU.equals(method) && !METHOD_AUTO.equals(method)) {
            return "ERR: temporary root is not running";
        }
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

    /** True once after a live temporary-root socket stops answering and su takes over. */
    static boolean consumeFallback() {
        boolean value = fellBack;
        fellBack = false;
        return value;
    }

    /** Human-readable root backend for Settings and diagnostics. */
    static String backend() {
        if (!guest && tempRootAlive()) return "LSPrivilege temporary root";
        if (!available()) return "none";
        if (guest) return "GsiBoot guest rootd";
        String probe = run("if [ -d /data/adb/ksu ] || command -v ksud >/dev/null 2>&1; then echo KernelSU; "
                + "elif [ -d /data/adb/ap ] || command -v apd >/dev/null 2>&1; then echo APatch; "
                + "elif command -v magisk >/dev/null 2>&1 || [ -d /data/adb/magisk ]; then echo Magisk; "
                + "elif command -v su >/dev/null 2>&1; then echo su; else echo none; fi").trim();
        return probe.isEmpty() ? "su" : probe;
    }

    /** Short label for the status hero; keeps long manager names readable. */
    static String shortBackend() {
        String b = backend();
        if (b.contains("guest rootd")) return "guest rootd";
        if (b.contains("temporary")) return "temporary root";
        if (b.contains("KernelSU")) return "KernelSU";
        if (b.contains("APatch")) return "APatch";
        if (b.contains("Magisk")) return "Magisk";
        return b;
    }

    /** True when the temporary-root daemon itself answers (never falls back to su). */
    static boolean tempRootAlive() {
        if (!socketPresent()) return false;
        try {
            return socketExec("id").contains("uid=0");
        } catch (IOException e) {
            return false;
        }
    }

    /** Starts a root process whose stdin we feed (used to stream big files into /data). */
    static Process open(String cmd) throws IOException {
        if (socketPresent() && (guest || usingTemp())) {
            try {
                return new SocketProcess(cmd);
            } catch (IOException ignored) {
                // Stale socket: fall back to su below.
            }
        }
        if (!guest && !METHOD_SU.equals(method) && !METHOD_AUTO.equals(method)) {
            throw new IOException("temporary root is not running");
        }
        return new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
    }

    /** Streams {@code in} into a root-owned file, returning root's output. */
    static String pipeTo(InputStream in, String destPath) throws Exception {
        Process p = open("cat > '" + destPath.replace("'", "'\\''") + "'");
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

    /** Copies a root-owned file into an ordinary output stream (slot export). */
    static void readTo(String path, OutputStream out) throws Exception {
        String safe = path.replace("'", "'\\''");
        Process p = open("cat '" + safe + "'");
        try (InputStream in = p.getInputStream()) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        p.waitFor();
    }

    /** Copies the bundled scripts and the zygote launcher into STAGE. */
    static void installScripts(Context c, Log log) throws Exception {
        // The guest is not a host. Its scripts are already in place and the host stage is
        // not visible from inside the guest image.
        if (guest) return;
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

    // ------------------------------------------------------------ temp-root IPC

    private static String socketExec(String cmd) throws IOException {
        LocalSocket socket = new LocalSocket();
        try {
            socket.connect(new LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM));
            OutputStream out = socket.getOutputStream();
            byte[] command = cmd.getBytes(StandardCharsets.UTF_8);
            writeHeader(out, command.length, 0L);
            out.write(command);
            out.flush();
            socket.shutdownOutput();
            return readAll(socket.getInputStream());
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private static void writeHeader(OutputStream out, int commandLength, long inputLength) throws IOException {
        ByteBuffer header = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(commandLength);
        header.putInt(0);
        header.putLong(inputLength);
        out.write(header.array());
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[1 << 16];
        int n;
        while ((n = in.read(chunk)) > 0) buffer.write(chunk, 0, n);
        return buffer.toString("UTF-8").trim();
    }

    /**
     * A {@link Process} backed by the temp-root socket. The input length is not
     * known up front, so the daemon reads until {@link #shutdownOutput()} closes
     * the client's write side.
     */
    private static final class SocketProcess extends Process {
        private final LocalSocket socket;
        private final OutputStream rawOutput;
        private boolean finished;

        SocketProcess(String cmd) throws IOException {
            socket = new LocalSocket();
            try {
                socket.connect(new LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM));
                rawOutput = socket.getOutputStream();
                byte[] command = cmd.getBytes(StandardCharsets.UTF_8);
                writeHeader(rawOutput, command.length, -1L);
                rawOutput.write(command);
                rawOutput.flush();
            } catch (IOException e) {
                try { socket.close(); } catch (IOException ignored) {}
                throw e;
            }
        }

        @Override public OutputStream getOutputStream() {
            return new FilterOutputStream(rawOutput) {
                @Override public void close() throws IOException {
                    // Closing a LocalSocket stream would close the whole socket,
                    // so only half-close the write side and keep reading output.
                    flush();
                    try { socket.shutdownOutput(); } catch (IOException ignored) {}
                }
            };
        }

        @Override public InputStream getInputStream() {
            try {
                return socket.getInputStream();
            } catch (IOException e) {
                return new ByteArrayInputStream(new byte[0]);
            }
        }

        @Override public InputStream getErrorStream() {
            return new ByteArrayInputStream(new byte[0]);
        }

        @Override public int waitFor() {
            try {
                byte[] chunk = new byte[1 << 16];
                InputStream in = socket.getInputStream();
                while (in.read(chunk) > 0) { /* drain */ }
            } catch (IOException ignored) {
            } finally {
                close();
            }
            return 0;
        }

        @Override public int exitValue() {
            if (!finished) throw new IllegalThreadStateException("process is still running");
            return 0;
        }

        @Override public void destroy() {
            close();
        }

        private void close() {
            finished = true;
            try { socket.close(); } catch (IOException ignored) {}
        }
    }
}
