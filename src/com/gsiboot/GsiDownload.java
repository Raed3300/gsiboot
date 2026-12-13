package com.gsiboot;

import android.content.Context;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.security.MessageDigest;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Downloads a catalog GSI into {@code $STAGE/images/<name>.raw}.
 *
 * <p>The artifact is cached first so it can be resumed with HTTP Range, hashed
 * before extraction, and cancelled cleanly. Extraction peels xz/gzip/zip/tar/7z
 * layers and expands Android sparse images.</p>
 */
final class GsiDownload {
    private static final int BUF = 1 << 20;
    private static final long PROGRESS_STEP = 256L << 20;

    private GsiDownload() {}

    /** Progress sink used by the activity and the foreground download service. */
    interface Observer {
        void line(String s);
        boolean cancelled();
        /** -1 when the total size is unknown. */
        void progress(int percent, String text);
    }

    static final class Cancelled extends IOException {
        Cancelled() { super("download cancelled"); }
    }

    private interface Writer { void write(OutputStream out) throws Exception; }

    static void run(Context c, Sources.Entry entry, Observer obs) throws Exception {
        if (!Root.available()) throw new IOException("root is not available");
        FreeSpace.require(c, entry, obs::line);
        Busybox.ensure(c, obs::line);

        String slug = Names.slug(entry.name, entry.version);
        File cache = new File(c.getCacheDir(), "gsiboot-" + slug + ".download");
        Set<String> urls = new LinkedHashSet<>(entry.urls);
        if (entry.url != null && !entry.url.isEmpty()) urls.add(entry.url);

        Exception last = null;
        for (String url : urls) {
            if (obs.cancelled()) throw new Cancelled();
            try {
                obs.line("downloading " + entry.label() + " from " + url);
                fetch(entry, url, cache, obs);
                verify(cache, entry, obs);
                extract(c, entry, cache, slug, obs);
                if (cache.isFile() && !cache.delete()) obs.line("could not delete the temporary download");
                Root.run("rm -rf " + Root.STAGE + "/apex_cache");
                c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE).edit().putString("image", slug).apply();
                obs.line("saved system image '" + slug + "' and selected it");
                return;
            } catch (Cancelled cancelled) {
                if (cache.isFile()) cache.delete();
                Root.run("rm -f " + Root.STAGE + "/images/" + slug + ".part");
                throw cancelled;
            } catch (Exception e) {
                last = e;
                obs.line("source failed: " + e.getMessage());
            }
        }
        if (cache.isFile()) cache.delete();
        throw last != null ? last : new IOException("no download URL for this entry");
    }

    /** Downloads the raw artifact, resuming a previous partial file when the server supports Range. */
    private static void fetch(Sources.Entry entry, String url, File cache, Observer obs) throws Exception {
        long have = cache.isFile() ? cache.length() : 0;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (obs.cancelled()) throw new Cancelled();
            HttpURLConnection conn;
            try {
                conn = Net.open(url, have);
            } catch (IOException e) {
                if (have > 0 && String.valueOf(e.getMessage()).contains("416")) {
                    cache.delete();
                    have = 0;
                    continue;
                }
                throw e;
            }
            try {
                int code = conn.getResponseCode();
                if (have > 0 && code != HttpURLConnection.HTTP_PARTIAL) {
                    // The mirror ignored Range; start over rather than append a second copy.
                    cache.delete();
                    have = 0;
                    conn.disconnect();
                    conn = Net.open(url, 0);
                    code = conn.getResponseCode();
                }
                long total = conn.getContentLengthLong();
                if (total > 0) total += have;
                if (have > 0) obs.line("resuming at " + Names.humanBytes(have));
                copyToFile(conn.getInputStream(), cache, have, total, obs);
                return;
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("the server would not resume the interrupted download");
    }

    private static void copyToFile(InputStream in, File cache, long have, long total, Observer obs)
            throws IOException {
        byte[] buffer = new byte[BUF];
        long done = have, next = done + PROGRESS_STEP;
        int n;
        int lastPercent = -1;
        try (OutputStream out = new FileOutputStream(cache, have > 0)) {
            while ((n = in.read(buffer)) > 0) {
                if (obs.cancelled()) throw new Cancelled();
                out.write(buffer, 0, n);
                done += n;
                if (total > 0) {
                    int pct = (int) Math.min(100, done * 100 / total);
                    if (pct != lastPercent) {
                        lastPercent = pct;
                        obs.progress(pct, Names.humanBytes(done) + " / " + Names.humanBytes(total));
                    }
                } else {
                    obs.progress(-1, Names.humanBytes(done));
                }
                if (done >= next) {
                    next = done + PROGRESS_STEP;
                    obs.line(total > 0
                            ? "  download " + Names.humanBytes(done) + " / " + Names.humanBytes(total)
                            : "  download " + Names.humanBytes(done));
                }
            }
            if (obs.cancelled()) throw new Cancelled();
        }
    }

    private static void verify(File cache, Sources.Entry entry, Observer obs) throws IOException {
        long actualSize = cache.length();
        if (entry.size > 0 && actualSize != entry.size) {
            cache.delete();
            throw new IOException("size mismatch: expected " + Names.humanBytes(entry.size)
                    + ", got " + Names.humanBytes(actualSize));
        }
        if (entry.verified()) {
            String digest = sha256(cache);
            if (!digest.equalsIgnoreCase(entry.sha256)) {
                cache.delete();
                throw new IOException("SHA-256 mismatch: expected " + entry.sha256 + ", got " + digest);
            }
            obs.line("SHA-256 verified");
        } else {
            obs.line("no SHA-256 published for this entry; the download was not verified");
        }
    }

    private static void extract(Context c, Sources.Entry entry, File cache, String slug, Observer obs)
            throws Exception {
        try (InputStream in = new BufferedInputStream(new FileInputStream(cache), BUF)) {
            byte[] magic = ImageStream.peek(in, 16);
            if (ImageStream.isSevenZip(magic)) {
                extractSevenZip(c, cache, slug, obs);
            } else {
                stage(c, slug, obs, out -> writeImage(in, out, obs), false);
            }
        }
    }

    /** Extracts a 7z file into the image store. Also used by Library uploads. */
    static void extractSevenZip(Context c, File archive, String slug, Root.Log log) throws Exception {
        extractSevenZip(c, archive, slug, new Observer() {
            @Override public void line(String s) { log.line(s); }
            @Override public boolean cancelled() { return false; }
            @Override public void progress(int percent, String text) { }
        });
    }

    private static void extractSevenZip(Context c, File archive, String slug, Observer obs) throws Exception {
        try (SevenZFile seven = new SevenZFile(archive)) {
            SevenZArchiveEntry chosen = null;
            long best = -1;
            for (SevenZArchiveEntry entry : seven.getEntries()) {
                if (entry.isDirectory()) continue;
                if (ImageStream.isImageName(entry.getName())) { chosen = entry; break; }
                if (entry.getSize() > best) { best = entry.getSize(); chosen = entry; }
            }
            if (chosen == null) throw new IOException("the 7z archive contains no image");
            obs.line("extracting " + chosen.getName());
            final SevenZArchiveEntry entry = chosen;
            stage(c, slug, obs, out -> writeImage(seven.getInputStream(entry), out, obs), true);
        }
    }

    private static void stage(Context c, String slug, Observer obs, Writer writer, boolean fromSevenZip)
            throws Exception {
        String part = Root.STAGE + "/images/" + slug + ".part";
        Root.run("mkdir -p " + Root.STAGE + "/images; rm -f " + part);
        Process p = Root.open("cat > " + part);
        ImageProbe out = new ImageProbe(p.getOutputStream(), obs);
        boolean ok = false;
        try {
            writer.write(out);
            out.close();
            p.waitFor();
            if (obs.cancelled()) throw new Cancelled();
            if (!out.isImage()) throw new IOException("not an ext4, EROFS or sparse image");
            ok = true;
        } finally {
            if (!ok) {
                p.destroy();
                Root.run("rm -f " + part);
            }
        }
        Root.run("mv -f " + part + " " + Root.STAGE + "/images/" + slug + ".raw");
        ImageMeta.store(c, slug, out.fs(), out.count(), out.sparse());
        obs.line("  wrote " + Names.humanBytes(out.count()));
    }

    /** Peels archives/compression until the image, then expands it when sparse. */
    private static void writeImage(InputStream raw, OutputStream out, Observer obs) throws IOException {
        BufferedInputStream in = ImageStream.open(raw, obs::line);
        byte[] magic = ImageStream.peek(in, 8);
        if (ImageStream.isSparse(magic)) {
            obs.line("expanding Android sparse image");
            SparseImage.expand(in, out, (done, total) -> {
                if (total > 0) obs.progress((int) Math.min(100, done * 100 / total),
                        Names.humanBytes(done) + " / " + Names.humanBytes(total));
                if (total > 0 && done % PROGRESS_STEP < BUF) {
                    obs.line("  image " + Names.humanBytes(done) + " / " + Names.humanBytes(total));
                }
            });
        } else {
            copy(in, out, -1, obs, "image");
        }
    }

    private static void copy(InputStream in, OutputStream out, long total, Observer obs, String what)
            throws IOException {
        byte[] buffer = new byte[BUF];
        long done = 0, next = PROGRESS_STEP;
        int n;
        while ((n = in.read(buffer)) > 0) {
            if (obs.cancelled()) throw new Cancelled();
            out.write(buffer, 0, n);
            done += n;
            if (total > 0) obs.progress((int) Math.min(100, done * 100 / total),
                    Names.humanBytes(done) + " / " + Names.humanBytes(total));
            if (done >= next) {
                next = done + PROGRESS_STEP;
                obs.line(total > 0
                        ? "  " + what + " " + Names.humanBytes(done) + " / " + Names.humanBytes(total)
                        : "  " + what + " " + Names.humanBytes(done));
            }
        }
    }

    static String slug(Sources.Entry entry) {
        return Names.slug(entry.name, entry.version);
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

    /** Detects the first image magic bytes while streaming and counts output. */
    private static final class ImageProbe extends FilterOutputStream {
        private final Observer obs;
        private long pos, count, next = PROGRESS_STEP;
        private int b0 = -1, b1 = -1;
        private final int[] erofs = {-1, -1, -1, -1};
        private boolean sparse;

        ImageProbe(OutputStream out, Observer obs) {
            super(out);
            this.obs = obs;
        }

        long count() { return count; }
        boolean sparse() { return sparse; }
        String fs() {
            if (erofs[0] == 0xE2 && erofs[1] == 0xE1 && erofs[2] == 0xF5 && erofs[3] == 0xE0) return "erofs";
            if (b0 == 0x53 && b1 == 0xEF) return "ext4";
            return "";
        }
        boolean isImage() {
            return (b0 == 0x53 && b1 == 0xEF) || fs().equals("erofs");
        }

        @Override public void write(int b) throws IOException {
            out.write(b);
            track(b);
        }

        @Override public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            if (pos <= 1081 && pos + len > 1024) {
                for (int i = 0; i < len; i++) {
                    long p = pos + i;
                    if (p == 1080) b0 = b[off + i] & 0xff;
                    else if (p == 1081) b1 = b[off + i] & 0xff;
                    else if (p >= 1024 && p <= 1027) erofs[(int) (p - 1024)] = b[off + i] & 0xff;
                }
            }
            if (pos <= 4 && pos + len > 0) {
                for (int i = 0; i < len; i++) {
                    long p = pos + i;
                    if (p >= 0 && p <= 3) {
                        int v = b[off + i] & 0xff;
                        if ((p == 0 && v == 0x3A) || (p == 1 && v == 0xFF)
                                || (p == 2 && v == 0x26) || (p == 3 && v == 0xED)) {
                            // ImageProbe only sees expanded sparse data, so marker detection is informational.
                            if (p == 3) sparse = true;
                        }
                    }
                }
            }
            pos += len;
            count += len;
            if (count >= next) {
                next = count + PROGRESS_STEP;
                obs.line("  wrote " + Names.humanBytes(count));
            }
        }

        private void track(int b) {
            if (pos == 1080) b0 = b & 0xff;
            else if (pos == 1081) b1 = b & 0xff;
            else if (pos >= 1024 && pos <= 1027) erofs[(int) (pos - 1024)] = b & 0xff;
            pos++;
            count++;
        }
    }
}
