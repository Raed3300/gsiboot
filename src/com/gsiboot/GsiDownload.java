package com.gsiboot;

import android.content.Context;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;

/** Streams a catalog GSI into {@code $STAGE/images/<name>.raw}, expanding archives and sparse images. */
final class GsiDownload {
    private static final int BUF = 1 << 20;
    private static final long PROGRESS_STEP = 256L << 20;

    private GsiDownload() {}

    private interface Writer { void write(OutputStream out) throws Exception; }

    static void run(Context c, Sources.Entry entry, Root.Log log) throws Exception {
        if (!Root.available()) throw new IOException("root is not available");
        Busybox.ensure(c, log);

        String slug = slug(entry);
        log.line("downloading " + entry.label() + " (" + entry.format + ")");
        Root.run("mkdir -p " + Root.STAGE + "/images; rm -f " + Root.STAGE + "/images/" + slug + ".part");

        HttpURLConnection conn = Net.open(entry.url);
        try (InputStream network = new BufferedInputStream(conn.getInputStream(), BUF)) {
            byte[] magic = ImageStream.peek(network, 16);
            if (ImageStream.isSevenZip(magic)) {
                File tmp = new File(c.getCacheDir(), slug + ".7z");
                log.line("saving 7z archive temporarily…");
                try (OutputStream out = new FileOutputStream(tmp)) {
                    copy(network, out, conn.getContentLengthLong(), log, "archive");
                }
                try {
                    extractSevenZip(tmp, slug, log);
                } finally {
                    if (!tmp.delete()) log.line("could not delete " + tmp);
                }
            } else {
                stage(slug, log, out -> writeImage(network, out, log));
            }
        } finally {
            conn.disconnect();
        }

        Root.run("rm -rf " + Root.STAGE + "/apex_cache");
        c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE).edit().putString("image", slug).apply();
        log.line("saved system image '" + slug + "' and selected it");
    }

    private static void extractSevenZip(File archive, String slug, Root.Log log) throws Exception {
        try (SevenZFile seven = new SevenZFile(archive)) {
            SevenZArchiveEntry chosen = null;
            long best = -1;
            for (SevenZArchiveEntry entry : seven.getEntries()) {
                if (entry.isDirectory()) continue;
                if (ImageStream.isImageName(entry.getName())) { chosen = entry; break; }
                if (entry.getSize() > best) { best = entry.getSize(); chosen = entry; }
            }
            if (chosen == null) throw new IOException("the 7z archive contains no image");
            log.line("extracting " + chosen.getName());
            final SevenZArchiveEntry entry = chosen;
            stage(slug, log, out -> writeImage(seven.getInputStream(entry), out, log));
        }
    }

    private static void stage(String slug, Root.Log log, Writer writer) throws Exception {
        String part = Root.STAGE + "/images/" + slug + ".part";
        Process p = Root.open("cat > " + part);
        ImageProbe out = new ImageProbe(p.getOutputStream(), log);
        boolean ok = false;
        try {
            writer.write(out);
            out.close();
            p.waitFor();
            if (!out.isImage()) throw new IOException("not an ext4, EROFS or sparse image");
            ok = true;
        } finally {
            if (!ok) {
                p.destroy();
                Root.run("rm -f " + part);
            }
        }
        Root.run("mv -f " + part + " " + Root.STAGE + "/images/" + slug + ".raw");
        log.line("  wrote " + (out.count() >> 20) + " MB");
    }

    /** Peels archives/compression until the image, then expands it when sparse. */
    private static void writeImage(InputStream raw, OutputStream out, Root.Log log) throws IOException {
        BufferedInputStream in = ImageStream.open(raw, log);
        byte[] magic = ImageStream.peek(in, 8);
        if (ImageStream.isSparse(magic)) {
            log.line("expanding Android sparse image");
            SparseImage.expand(in, out, (done, total) -> {
                if (progress(done, total, log)) log.line("  " + (done >> 20) + " / " + (total >> 20) + " MB");
            });
        } else {
            copy(in, out, -1, log, "image");
        }
    }

    private static void copy(InputStream in, OutputStream out, long total, Root.Log log, String what)
            throws IOException {
        byte[] buffer = new byte[BUF];
        long done = 0, next = PROGRESS_STEP;
        int n;
        while ((n = in.read(buffer)) > 0) {
            out.write(buffer, 0, n);
            done += n;
            if (done >= next) {
                next = done + PROGRESS_STEP;
                log.line(total > 0
                        ? "  " + what + " " + (done >> 20) + " / " + (total >> 20) + " MB"
                        : "  " + what + " " + (done >> 20) + " MB");
            }
        }
    }

    private static boolean progress(long done, long total, Root.Log log) {
        if (done == 0 || total <= 0) return false;
        return done % (PROGRESS_STEP) < BUF;
    }

    static String slug(Sources.Entry entry) {
        String raw = entry.name + "-" + entry.version;
        String s = raw.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("_+", "_");
        if (s.length() > 72) s = s.substring(0, 72);
        return s.isEmpty() ? "gsi" : s;
    }

    /** Detects the first image magic bytes while streaming and counts output. */
    private static final class ImageProbe extends FilterOutputStream {
        private final Root.Log log;
        private long pos, count, next = PROGRESS_STEP;
        private int b0 = -1, b1 = -1;
        private final int[] erofs = {-1, -1, -1, -1};

        ImageProbe(OutputStream out, Root.Log log) {
            super(out);
            this.log = log;
        }

        long count() { return count; }
        boolean isImage() {
            return (b0 == 0x53 && b1 == 0xEF)
                    || (erofs[0] == 0xE2 && erofs[1] == 0xE1 && erofs[2] == 0xF5 && erofs[3] == 0xE0);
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
            pos += len;
            count += len;
            if (count >= next) {
                next = count + PROGRESS_STEP;
                log.line("  wrote " + (count >> 20) + " MB");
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
