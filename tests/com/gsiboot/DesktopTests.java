package com.gsiboot;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Desktop test harness (no Android runtime): names, magic detection and archive extraction. */
public final class DesktopTests {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        names();
        magic();
        zipAndGzip();
        tar();
        version();
        profiles();
        storage();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static void names() {
        check("PixelOS-17".equals(Names.slug("PixelOS", "17")), "slug keeps safe characters");
        check("a_b_c".equals(Names.slug("a/b c", "")), "slug replaces separators");
        check("gsi".equals(Names.slug("", "")), "slug has a fallback");
        check("x_y".equals(Names.clean("x y")), "clean replaces spaces");
        check("overlays".equals(Names.clean("../../../overlays")), "clean removes traversal characters");
        check("xz".equals(Names.format("https://x/system.img.xz?download=1", "")), "format from xz URL");
        check("7z".equals(Names.format("https://x/a.7z", "")), "format from 7z URL");
        check("raw".equals(Names.format("https://x/system.img", "")), "format falls back to raw");
        check("tar.xz".equals(Names.format("https://x/a.tar.xz", "")), "format detects tar.xz");
        check(Names.isArchive("xz") && Names.isArchive("tar.gz") && !Names.isArchive("raw"), "archive detection");
        check(Names.humanBytes(1024L * 1024 * 1024).contains("1.00 GB"), "human bytes");
    }

    private static void magic() {
        check(ImageStream.isXz(new byte[] {(byte) 0xFD, '7', 'z', 'X', 'Z', 0}), "xz magic");
        check(ImageStream.isGzip(new byte[] {0x1F, (byte) 0x8B}), "gzip magic");
        check(ImageStream.isZip(new byte[] {'P', 'K', 3, 4}), "zip magic");
        check(ImageStream.isSevenZip(new byte[] {'7', 'z', (byte) 0xBC, (byte) 0xAF, 0x27, 0x1C}), "7z magic");
        check(ImageStream.isSparse(new byte[] {0x3A, (byte) 0xFF, 0x26, (byte) 0xED}), "sparse magic");
        check(ImageStream.isImageName("system.img") && ImageStream.isImageName("system.img.xz")
                && ImageStream.isImageName("boot.raw.gz") && !ImageStream.isImageName("readme.txt"), "image names");
    }

    private static void zipAndGzip() throws Exception {
        byte[] data = "fake ext4 payload".getBytes(StandardCharsets.UTF_8);
        File zip = File.createTempFile("gsiboot-test", ".zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("nested/system.img"));
            out.write(data);
            out.closeEntry();
        }
        check(Arrays.equals(data, extract(zip)), "zip extraction finds system.img");

        File gz = File.createTempFile("gsiboot-test", ".gz");
        try (GZIPOutputStream out = new GZIPOutputStream(new FileOutputStream(gz))) {
            out.write(data);
        }
        check(Arrays.equals(data, extract(gz)), "gzip extraction");
        zip.delete();
        gz.delete();
    }

    private static void tar() throws Exception {
        byte[] data = "tar image".getBytes(StandardCharsets.UTF_8);
        File tar = File.createTempFile("gsiboot-test", ".tar");
        try (TarArchiveOutputStream out = new TarArchiveOutputStream(new FileOutputStream(tar))) {
            TarArchiveEntry entry = new TarArchiveEntry("images/system.img");
            entry.setSize(data.length);
            out.putArchiveEntry(entry);
            out.write(data);
            out.closeArchiveEntry();
        }
        check(Arrays.equals(data, extract(tar)), "tar extraction finds system.img");
        tar.delete();
    }

    private static void version() {
        check(Update.newer("0.6", "0.5"), "newer 0.6 > 0.5");
        check(!Update.newer("0.5", "0.6"), "older 0.5 < 0.6");
        check(!Update.newer("0.6.0", "0.6"), "equal versions");
        check(Update.newer("0.10", "0.9"), "numeric version compare");
    }

    private static void profiles() {
        BootProfiles.Profile p = new BootProfiles.Profile();
        p.name = "Pixel";
        p.image = "pixel.raw";
        p.udata = "pixel.img";
        p.fixes = "a,b";
        p.permissive = false;
        BootProfiles.Profile copy = p.copy();
        check("Pixel".equals(copy.name) && "pixel.raw".equals(copy.image), "profile copy keeps values");
        check(p.summary().contains("pixel.raw") && p.summary().contains("2 fixes")
                && p.summary().contains("enforcing"), "profile summary describes the whole setup");
        BootProfiles.Profile plain = new BootProfiles.Profile();
        check(plain.summary().contains("no image") && plain.summary().contains("permissive"),
                "empty profile summary has defaults");
        check(Root.METHOD_AUTO.equals(plain.rootMethod), "profile defaults to automatic root");
    }

    private static void storage() {
        java.util.List<Storage.Item> items = Storage.parse("system|1048576|1700000000\n"
                + "broken\n\nuserdata|2097152|0\n");
        check(items.size() == 2, "storage parser skips malformed lines");
        check("system".equals(items.get(0).name) && items.get(0).size == 1048576L,
                "storage parser reads names and sizes");
        check(items.get(1).modified == 0L, "storage parser keeps missing timestamps");
        check(Storage.parse(null).isEmpty() && Storage.parse("").isEmpty(),
                "storage parser tolerates empty output");
    }

    private static byte[] extract(File file) throws Exception {
        try (InputStream in = new FileInputStream(file)) {
            BufferedInputStream image = ImageStream.open(in, s -> {});
            return readAll(image);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }
}
