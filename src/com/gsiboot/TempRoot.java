package com.gsiboot;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Temporary root via the vendored LSPrivilege exploit (CVE-2026-43499).
 *
 * The exploit roots a forked child, which execs {@code rootd}; the daemon then
 * serves root commands to this app only. It needs an exact match for
 * {@code uname -r} among the bundled kernel profiles.
 */
final class TempRoot {
    private static final String PROFILE_DIR = "profiles";

    private TempRoot() {}

    /** The host kernel release, as matched by LSPrivilege profiles. */
    static String kernelRelease() {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new java.io.FileInputStream("/proc/sys/kernel/osrelease"), StandardCharsets.UTF_8))) {
            String line = r.readLine();
            return line == null ? "" : line.trim();
        } catch (IOException e) {
            return "";
        }
    }

    static String profileAsset(String release) {
        return PROFILE_DIR + "/" + release + ".bin";
    }

    /** True when this kernel has a bundled LSPrivilege profile. */
    static boolean hasProfile(Context c) {
        String release = kernelRelease();
        if (release.isEmpty()) return false;
        try (InputStream ignored = c.getAssets().open(profileAsset(release))) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Once the daemon is up the socket is preferred. An explicit su-only choice
     * would hide the socket, so switch it back to automatic (which tries the
     * socket first and keeps su as a fallback after a reboot).
     */
    private static void activate(Context c) {
        if (Root.METHOD_SU.equals(Root.method())) Root.setMethod(c, Root.METHOD_AUTO);
    }

    /**
     * Starts the exploit and waits for the root daemon to answer.
     *
     * @return true when {@link Root} can run commands through the temp-root socket.
     */
    static boolean grant(Context c, Root.Log log) throws Exception {
        if (Root.tempRootAlive()) {
            activate(c);
            log.line("temporary root is already active");
            return true;
        }

        String release = kernelRelease();
        if (release.isEmpty()) {
            log.line("cannot read the kernel release from /proc/sys/kernel/osrelease");
            return false;
        }
        String profile = profileAsset(release);
        try (InputStream ignored = c.getAssets().open(profile)) {
            log.line("kernel profile: " + release);
        } catch (IOException e) {
            log.line("no bundled LSPrivilege profile for kernel " + release);
            log.line("temporary root only supports kernels listed in assets/profiles");
            return false;
        }

        File dir = Root.tempDir(c);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);

        // targetSdk 29+ blocks exec from app-writable storage, so the binaries
        // are packaged as JNI libs and run from the installer-extracted dir.
        File binary = nativeBinary(c, "liblsprivilege.so");
        File rootd = nativeBinary(c, "librootd.so");
        File profileFile = copyAsset(c, profile, new File(dir, "profile.bin"));

        File socket = new File(dir, "rootd.sock");
        if (socket.exists() && !socket.delete()) log.line("could not remove the stale root socket");

        log.line("starting LSPrivilege exploit (this can take a few minutes)");
        ProcessBuilder builder = new ProcessBuilder(
                binary.getAbsolutePath(),
                "--load-prebuilt-profile", profileFile.getAbsolutePath());
        // rootd inherits the exploit's stdout, so a pipe would never reach EOF
        // while the daemon is alive. Log to a file and read it after exit.
        File exploitLog = new File(dir, "exploit.log");
        builder.directory(dir).redirectErrorStream(true).redirectOutput(exploitLog);
        Map<String, String> env = builder.environment();
        env.put("LSPRIVILEGE_HOME", dir.getAbsolutePath());
        env.put("TMPDIR", dir.getAbsolutePath());
        env.put("HOME", dir.getAbsolutePath());
        env.put("GSIBOOT_ROOTD", rootd.getAbsolutePath());
        env.put("GSIBOOT_ROOTD_SOCKET", socket.getAbsolutePath());
        env.put("GSIBOOT_ROOTD_UID", String.valueOf(android.os.Process.myUid()));

        Process process = builder.start();
        boolean finished = process.waitFor(10, TimeUnit.MINUTES);
        if (!finished) {
            process.destroyForcibly();
            log.line("exploit timed out");
            return false;
        }
        logExploitOutput(exploitLog, log);
        log.line("exploit exited with code " + process.exitValue());

        // The root script is forked after the exploit reports success; give the
        // daemon a moment to create its socket and answer a probe.
        for (int i = 0; i < 100; i++) {
            if (Root.tempRootAlive()) {
                activate(c);
                log.line("temporary root active: " + Root.run("id"));
                return true;
            }
            Thread.sleep(100);
        }
        log.line("exploit finished but the root daemon did not answer");
        return false;
    }

    private static void logExploitOutput(File file, Root.Log log) {
        if (!file.isFile()) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new java.io.FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isEmpty()) log.line("  " + line);
            }
        } catch (IOException e) {
            log.line("could not read the exploit log: " + e.getMessage());
        }
    }

    private static File nativeBinary(Context c, String name) throws IOException {
        String dir = c.getApplicationInfo().nativeLibraryDir;
        if (dir == null || dir.isEmpty()) throw new IOException("native library directory is unavailable");
        File binary = new File(dir, name);
        if (!binary.isFile()) throw new IOException("missing " + name + " in " + dir);
        return binary;
    }

    private static File copyAsset(Context c, String assetName, File destination) throws IOException {
        File parent = destination.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("cannot create " + parent);
        }
        try (InputStream in = c.getAssets().open(assetName);
             OutputStream out = new FileOutputStream(destination)) {
            byte[] buffer = new byte[1 << 16];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        }
        return destination;
    }
}
