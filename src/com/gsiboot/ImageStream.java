package com.gsiboot;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.tukaani.xz.XZInputStream;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Unwraps the layers a GSI download may arrive in and stops at the image
 * stream: xz, gzip, zip, tar (including .tar.xz) and plain images.
 *
 * <p>Each layer is peeled recursively, so {@code system.img.xz} inside a zip or
 * {@code .tar.xz} works. 7z needs random access and is handled separately by
 * {@link GsiDownload}.
 */
final class ImageStream {
    static final int BUF = 1 << 20;
    private static final int MAX_LAYERS = 8;

    private ImageStream() {}

    /** Returns a buffered stream positioned at the image data (not EOF). */
    static BufferedInputStream open(InputStream raw, Root.Log log) throws IOException {
        BufferedInputStream in = buffered(raw);
        for (int layer = 0; layer < MAX_LAYERS; layer++) {
            byte[] magic = peek(in, 512);
            if (isXz(magic)) {
                log.line("xz detected, decompressing");
                in = buffered(new XZInputStream(in));
            } else if (isGzip(magic)) {
                log.line("gzip detected, decompressing");
                in = buffered(new GZIPInputStream(in, BUF));
            } else if (isZip(magic)) {
                ZipInputStream zip = new ZipInputStream(in);
                ZipEntry entry = firstImage(zip);
                if (entry == null) throw new IOException("the zip contains no .img/.raw/.bin entry");
                log.line("extracting " + entry.getName());
                in = buffered(zip);
            } else if (isTar(magic)) {
                TarArchiveInputStream tar = new TarArchiveInputStream(in);
                TarArchiveEntry entry = firstImage(tar);
                if (entry == null) throw new IOException("the tar contains no .img/.raw/.bin entry");
                log.line("extracting " + entry.getName());
                in = buffered(tar);
            } else if (isSevenZip(magic)) {
                throw new IOException("7z archive: use the Catalog page for automatic extraction, "
                        + "or extract it on a PC first");
            } else {
                return in;
            }
        }
        throw new IOException("archive nesting is too deep");
    }

    private static ZipEntry firstImage(ZipInputStream zip) throws IOException {
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null) {
            if (!entry.isDirectory() && isImageName(entry.getName())) return entry;
        }
        return null;
    }

    private static TarArchiveEntry firstImage(TarArchiveInputStream tar) throws IOException {
        TarArchiveEntry entry;
        while ((entry = tar.getNextTarEntry()) != null) {
            if (!entry.isDirectory() && isImageName(entry.getName())) return entry;
        }
        return null;
    }

    /** Matches system.img, system.img.xz, super.img, boot.raw.gz, … */
    static boolean isImageName(String name) {
        String n = name.toLowerCase(Locale.US);
        return n.endsWith(".img") || n.endsWith(".raw") || n.endsWith(".bin")
                || n.contains(".img.") || n.contains(".raw.") || n.contains(".bin.");
    }

    static BufferedInputStream buffered(InputStream in) {
        return in instanceof BufferedInputStream ? (BufferedInputStream) in : new BufferedInputStream(in, BUF);
    }

    /** Peeks at the next bytes and restores the stream position. */
    static byte[] peek(InputStream in, int count) throws IOException {
        in.mark(count);
        byte[] out = new byte[count];
        int got = 0, n;
        while (got < count && (n = in.read(out, got, count - got)) > 0) got += n;
        in.reset();
        return got == count ? out : Arrays.copyOf(out, got);
    }

    static boolean isXz(byte[] m) {
        return m.length >= 6 && (m[0] & 0xff) == 0xFD && m[1] == '7' && m[2] == 'z'
                && m[3] == 'X' && m[4] == 'Z' && m[5] == 0;
    }

    static boolean isGzip(byte[] m) {
        return m.length >= 2 && (m[0] & 0xff) == 0x1F && (m[1] & 0xff) == 0x8B;
    }

    static boolean isZip(byte[] m) {
        return m.length >= 4 && m[0] == 'P' && m[1] == 'K'
                && ((m[2] == 3 && m[3] == 4) || (m[2] == 5 && m[3] == 6));
    }

    static boolean isSevenZip(byte[] m) {
        return m.length >= 6 && m[0] == '7' && m[1] == 'z' && (m[2] & 0xff) == 0xBC
                && (m[3] & 0xff) == 0xAF && m[4] == 0x27 && m[5] == 0x1C;
    }

    static boolean isSparse(byte[] m) {
        return m.length >= 4 && (m[0] & 0xff) == 0x3A && (m[1] & 0xff) == 0xFF
                && (m[2] & 0xff) == 0x26 && (m[3] & 0xff) == 0xED;
    }

    /** POSIX tar has "ustar" at offset 257. */
    static boolean isTar(byte[] m) {
        return m.length >= 262 && m[257] == 'u' && m[258] == 's' && m[259] == 't'
                && m[260] == 'a' && m[261] == 'r';
    }
}
