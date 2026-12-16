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
        bootDiag();
        guestRoot();
        guestSlots();
        downloadQueue();
        hostApps();
        localization();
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
        java.util.List<Storage.Item> du = Storage.parseDu("1024 /data/local/tmp/gsiboot/userdata/a.img\n");
        check(du.size() == 1 && du.get(0).size == 1048576L, "du parser converts KiB to bytes");
        java.util.List<java.util.List<String>> groups = Storage.duplicateGroups(
                "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789  /a.img\n"
                + "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789  /b.img\n"
                + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff  /c.img\n"
                + "not-a-hash  /d.img\n");
        check(groups.size() == 1 && groups.get(0).size() == 2, "duplicate hashes group matching files");
        check("data.img".equals(Storage.backupImageEntry("data.img\n")), "backup image entry is accepted");
        check(Storage.backupImageEntry("../data.img").isEmpty()
                && Storage.backupImageEntry("dir/data.img").isEmpty(), "backup entry rejects paths");
        check(Storage.pruneCommand("/stage", 7).contains("*.part")
                && Storage.pruneCommand("/stage", 7).contains("-delete"), "prune command targets .part files");
    }

    private static void bootDiag() {
        String env = BootDiag.resultText("failed", "zygote_died", "guest zygote disappeared",
                "Pixel", 1700000000L, 1700000100L);
        BootDiag.Result r = BootDiag.parse(env);
        check(r.present() && r.failed() && "zygote_died".equals(r.reason), "boot result parses fields");
        check("guest zygote disappeared".equals(r.detail) && "Pixel".equals(r.profile),
                "boot result keeps detail and profile");
        check(r.attempt == 1700000000L && r.time == 1700000100L, "boot result keeps timestamps");
        check(!BootDiag.parse("").present(), "empty boot result is absent");
        String line = BootDiag.historyLine(1700000100L, "success", "guest_up", "Pixel", "Home screen reached");
        BootDiag.Result h = BootDiag.parseHistoryLine(line);
        check(h.success() && "guest_up".equals(h.reason) && "Pixel".equals(h.profile),
                "boot history line round-trips");
        check(BootDiag.history("a\n\n b \n").size() == 2, "boot history skips blank lines");
        check("Guest zygote died".equals(BootDiag.title("zygote_died")), "failure title is readable");
        check(BootDiag.advice("boot_timeout").contains("window"), "failure advice is practical");
        check(BootDiag.advice("host_return").isEmpty(), "manual return has no failure advice");
    }

    private static void guestRoot() {
        long now = 1700000000L;
        String allow = GuestRoot.line(10123, "com.example.app", now + 3600) + "\n"
                + GuestRoot.line(10124, "com.example.other", GuestRoot.FOREVER) + "\n"
                + GuestRoot.line(10125, "com.example.expired", now - 1) + "\n";
        java.util.List<GuestRoot.Grant> grants = GuestRoot.parseAllow(allow, now);
        check(grants.size() == 3, "allowlist parses every line");
        check(grants.get(0).active(now) && grants.get(0).expires == now + 3600,
                "timed grant is active before expiry");
        check(grants.get(1).active(now) && grants.get(1).expires == 0,
                "forever grant stays active");
        check(!grants.get(2).active(now), "expired grant is inactive");
        check(GuestRoot.expiryFor("1 hour", now) == now + 3600L
                && GuestRoot.expiryFor("24 hours", now) == now + 86400L
                && GuestRoot.expiryFor("anything", now) == 0L, "expiry labels map to epochs");
        check("Forever".equals(GuestRoot.expiryLabel(0, now)), "forever label");
        check("Expired".equals(GuestRoot.expiryLabel(now - 1, now)), "expired label");
        GuestRoot.Grant g = new GuestRoot.Grant();
        g.uid = 10123;
        g.pkg = "com.example.app";
        g.expires = now + 7200;
        String updated = GuestRoot.putGrant(allow, g);
        check(GuestRoot.parseAllow(updated, now).size() == 3
                && updated.split("10123").length == 2, "putGrant replaces without duplicating");
        String removed = GuestRoot.removeGrant(updated, 10123);
        check(!removed.contains("10123") && removed.contains("10124"), "removeGrant drops one uid");
        String requests = "1700000000 10123 55\n1700000001 10124 77\n";
        check(GuestRoot.parseRequests(requests).size() == 2
                && GuestRoot.parseRequests(requests).get(0).pid == 55, "requests parse uid and pid");
        check(!GuestRoot.removeRequestsUid(requests, 10123).contains("10123"),
                "approving a request drops that uid");
        check(!GuestRoot.removeRequest(requests, 1700000001L, 10124, 77).contains("10124"),
                "denying a request drops one line");
        check(GuestRoot.parseDenials("x rejected peer uid=1\nnormal line\nDENY uid=2\n").size() == 2,
                "denials filter the daemon log");
        check(GuestRoot.parseAudit("a\n\n b\n").size() == 2, "audit log skips blank lines");
    }

    private static void guestSlots() {
        check("slot_a".equals(GuestSlots.safeName("slot a")), "slot name is cleaned");
        check("slot-slot_a".equals(GuestSlots.udataName("slot a")), "slot userdata name");
        check(GuestSlots.dir("/stage", "slot a").endsWith("/slots/slot_a"), "slot directory");
        check(GuestSlots.snapshotPath("/stage", "a").endsWith("/slots/a/snapshot.tgz"),
                "slot snapshot path");
        java.util.List<GuestSlots.Slot> slots = new java.util.ArrayList<>();
        GuestSlots.Slot a = new GuestSlots.Slot();
        a.name = "daily";
        a.image = "pixel";
        a.udata = "slot-daily";
        GuestSlots.upsert(slots, a);
        a.image = "changed";
        GuestSlots.Slot copy = new GuestSlots.Slot();
        copy.name = "daily";
        copy.image = "work";
        GuestSlots.upsert(slots, copy);
        check(slots.size() == 1 && "work".equals(GuestSlots.find(slots, "daily").image),
                "slot upsert replaces by name");
        GuestSlots.Slot snap = GuestSlots.find(slots, "daily");
        snap.snapshot = 1;
        check(GuestSlots.find(slots, "daily").hasSnapshot(), "slot snapshot marker");
        check(GuestSlots.summary(snap, 1024).contains("work")
                && GuestSlots.summary(snap, 1024).contains("snapshot"), "slot summary");
        check(GuestSlots.remove(slots, "daily") && slots.isEmpty(), "slot removal");
    }

    private static Sources.Entry entry(String name, String version) {
        return new Sources.Entry("id-" + name, name, version, "16", "https://example.com/a.img",
                null, "raw", "test", "", 0, "", "arm64", "arm64", "");
    }

    private static void downloadQueue() {
        java.util.List<Sources.Entry> q = new java.util.ArrayList<>();
        Sources.Entry a = entry("Pixel", "16");
        Sources.Entry b = entry("Lineage", "17");
        check(DownloadQueue.add(q, a), "queue adds a new entry");
        check(!DownloadQueue.add(q, entry("Pixel", "16")), "queue rejects duplicates");
        check(DownloadQueue.add(q, b) && q.size() == 2, "queue keeps order");
        check(DownloadQueue.contains(q, DownloadQueue.slug(a)), "queue contains slug");
        check(DownloadQueue.summary(q).contains("Pixel") && DownloadQueue.summary(q).contains("2. Lineage"),
                "queue summary numbers entries");
        check(DownloadQueue.remove(q, DownloadQueue.slug(a)) && q.size() == 1, "queue removes by slug");
        Sources.Entry popped = DownloadQueue.pop(q);
        check(popped != null && "Lineage".equals(popped.name) && q.isEmpty(), "queue pops front");
        check(DownloadQueue.sizeOf("") == 0 && DownloadQueue.contains(new java.util.ArrayList<>(), "x") == false,
                "queue tolerates empty input");
    }

    private static void hostApps() {
        java.util.List<String> paths = HostApps.parsePmPath(
                "package:/data/app/base.apk\npackage:/data/app/split_config.arm64.apk\nnoise\n");
        check(paths.size() == 2 && paths.get(0).endsWith("base.apk"), "pm path parses apk paths");
        check("com.example_app".equals(HostApps.safePkg("com.example/app")), "host package name is sanitized");
        check("base.apk".equals(HostApps.safeApkName("/data/app/base.apk"))
                && "split.apk".equals(HostApps.safeApkName("/data/split")), "apk file name is sanitized");
        String line = HostApps.listLine("com.example", "Example | App", 2);
        java.util.List<HostApps.Staged> list = HostApps.parseList(line + "\nbad line\n");
        check(list.size() == 1 && "com.example".equals(list.get(0).pkg)
                && "Example App".equals(list.get(0).label) && list.get(0).files == 2,
                "host app list parses staged entries");
    }

    private static void localization() {
        L.use("en");
        check("Boot failed".equals(L.t("Boot failed")), "English leaves strings unchanged");
        check(!L.rtl(), "English is left to right");
        check("Download failed: x".equals(L.f("Download failed: %s", "x")),
                "English format keeps its arguments");
        L.use("ar");
        check(L.rtl(), "Arabic requests right-to-left layout");
        check("فشل التشغيل".equals(L.t("Boot failed")), "Arabic translates a label");
        check("بانتظار Wi-Fi".equals(L.t("Waiting for Wi-Fi")),
                "Arabic translates the Wi-Fi wait state");
        check(L.name("ar").equals("العربية"), "language names come from tags");
        L.use("it");
        check("Avvio non riuscito".equals(L.t("Boot failed")), "Italian translates a label");
        check("Coda in pausa".equals(L.t("Queue paused")), "Italian translates queue state");
        L.use("pl");
        check(!L.t("Boot failed").equals("Boot failed"), "Polish translates a label");
        L.use("zh");
        check(!L.t("Boot failed").equals("Boot failed"), "Chinese translates a label");
        L.use("ko");
        check(!L.t("Boot failed").equals("Boot failed"), "Korean translates a label");
        check(L.t("Boot failed").length() > 0, "Korean translation is non-empty");

        String[] release = {
                "Waiting for Wi-Fi", "Queue paused", "Resuming queue", "Queue cleared",
                "Download cancelled", "Downloading…", "Preparing…", "Pausing…", "Cancelling…",
                "GSI downloads", "Guest slots", "Host apps", "Slot usage", "Pending requests",
                "Granted until", "Staged", "No apps staged", "No guest slots yet"
        };
        for (String language : new String[] {"ar", "it", "pl", "zh", "ko"}) {
            L.use(language);
            for (String key : release) {
                String translated = L.t(key);
                check(!translated.isEmpty() && !translated.equals(key),
                        language + " translates release string: " + key);
            }
        }

        L.use("ar");
        check(L.f("Download failed: %s", "x").contains("x"),
                "Arabic format keeps its arguments");
        L.use("de");
        check("en".equals(L.tag()) && !L.rtl(), "unsupported languages fall back to English");
        check("Boot failed".equals(L.t("Boot failed")), "fallback leaves strings unchanged");
        L.use("en");
        check("en".equals(L.tag()), "English can be selected explicitly");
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
