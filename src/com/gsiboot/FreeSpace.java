package com.gsiboot;

import android.content.Context;
import android.os.StatFs;

import java.io.IOException;

/** Free-space guard for downloads and extraction. */
final class FreeSpace {
    private static final long HEADROOM = 256L << 20;

    private FreeSpace() {}

    static long available(String path) {
        try {
            return new StatFs(path).getAvailableBytes();
        } catch (Exception e) {
            return -1;
        }
    }

    static long availableFor(Context c) {
        return available(c.getCacheDir().getAbsolutePath());
    }

    /** Aborts before a download if the cache or image store cannot hold the artifact and the expanded image. */
    static void require(Context c, Sources.Entry entry, Root.Log log) throws IOException {
        long artifact = entry.size > 0 ? entry.size : 0;
        long cacheFree = availableFor(c);
        long stageFree = available(Root.STAGE);

        long cacheNeed = artifact > 0 ? artifact + HEADROOM : HEADROOM;
        if (cacheFree >= 0 && cacheFree < cacheNeed) {
            throw new IOException("Not enough space in the app cache: need about "
                    + Names.humanBytes(cacheNeed) + ", only " + Names.humanBytes(cacheFree)
                    + " free. Free up storage and retry.");
        }

        // Archives can expand a lot; keep a generous estimate. Unknown sizes still get a floor so a
        // nearly-full device fails early instead of halfway through the image.
        long imageNeed = artifact > 0
                ? (Names.isArchive(entry.format) ? artifact * 3 : artifact + HEADROOM)
                : (2L << 30);
        if (stageFree >= 0 && stageFree < imageNeed) {
            throw new IOException("Not enough space for the GSI: need about "
                    + Names.humanBytes(imageNeed) + " at " + Root.STAGE + ", only "
                    + Names.humanBytes(stageFree) + " free.");
        }
        if (log != null) {
            log.line("space check: cache " + Names.humanBytes(cacheFree)
                    + ", images " + Names.humanBytes(stageFree));
        }
    }

    static boolean enoughForImage(String path, long bytes) {
        long free = available(path);
        return free < 0 || free >= bytes;
    }
}
