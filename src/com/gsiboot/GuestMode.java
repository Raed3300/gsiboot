package com.gsiboot;

import android.content.Context;

import java.io.File;

/** Tells the same APK whether it is running in the host Android or inside a running guest. */
final class GuestMode {
    static final String MARKER = "guest.marker";

    private GuestMode() {}

    static boolean isGuest(Context c) {
        // gsi_switch.sh writes this into the guest app's private data after installing it.
        if (c != null && new File(c.getFilesDir(), MARKER).exists()) return true;

        // Compatibility with a guest installed by an older release: the host stage contains
        // gsi_switch.sh, the guest copy only has guest_helpers.sh.
        return !new File(Root.STAGE + "/gsi_switch.sh").exists()
                && new File("/data/local/tmp/guest_helpers.sh").exists();
    }

    static String markerPath(Context c) {
        return new File(c.getFilesDir(), MARKER).getAbsolutePath();
    }
}
