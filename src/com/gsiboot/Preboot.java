package com.gsiboot;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;

import java.util.ArrayList;
import java.util.List;

/** Pre-boot checklist: catches the common reasons a guest boot ends in a black screen. */
final class Preboot {
    static final class Check {
        final String name;
        final boolean ok;
        final boolean fatal;
        final String detail;

        Check(String name, boolean ok, boolean fatal, String detail) {
            this.name = name;
            this.ok = ok;
            this.fatal = fatal;
            this.detail = detail;
        }
    }

    private Preboot() {}

    static List<Check> run(Context c) {
        SharedPreferences prefs = c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE);
        List<Check> out = new ArrayList<>();

        boolean root = Root.available();
        out.add(new Check("Root", root, true,
                root ? Root.shortBackend() : "not available; grant su or start temporary root"));

        String image = prefs.getString("image", "");
        boolean imageOk = root && !image.isEmpty()
                && Root.run("[ -f '" + Root.STAGE + "/images/" + image + ".raw' ] && echo yes").contains("yes");
        out.add(new Check("System image", imageOk, true,
                image.isEmpty() ? "choose one in Library or the Catalog" : image));

        String udata = prefs.getString("udata", "");
        boolean udataOk = root && !udata.isEmpty()
                && Root.run("[ -f '" + Root.STAGE + "/userdata/" + udata + ".img' ] && echo yes").contains("yes");
        out.add(new Check("Userdata", udataOk, true,
                udata.isEmpty() ? "create a partition in Library" : udata));

        boolean bb = root && Busybox.available();
        out.add(new Check("BusyBox", bb, true,
                bb ? (Busybox.present() ? "staged copy" : "provided by the root manager") : "download it in Settings"));

        if (root) {
            String se = Root.run("getenforce").trim();
            boolean permissive = !"Enforcing".equalsIgnoreCase(se);
            out.add(new Check("SELinux", permissive, false,
                    se.isEmpty() ? "unknown" : se + (permissive ? "" : "; enable permissive while the guest runs")));
            // In Automatic mode su is a valid backend, so the kernel profile and temporary
            // socket are only relevant when temporary root is selected or already active.
            boolean tempSelected = Root.METHOD_TEMP.equals(Root.method());
            boolean tempActive = Root.tempRootAlive();
            if (tempSelected || tempActive) {
                boolean profile = TempRoot.hasProfile(c);
                out.add(new Check("Kernel profile", profile, tempSelected,
                        profile ? TempRoot.kernelRelease() : "no bundled profile for " + TempRoot.kernelRelease()));
                out.add(new Check("Temporary root", tempActive, tempSelected,
                        tempActive ? "socket is answering" : "socket is down; run Get temporary root again"));
            }
        }

        long free = FreeSpace.available(Root.STAGE);
        out.add(new Check("Storage", free < 0 || free > (1L << 30), false,
                free < 0 ? "unknown" : Names.humanBytes(free) + " free for the guest"));

        int battery = battery(c);
        out.add(new Check("Battery", battery < 0 || battery >= 20, false,
                battery < 0 ? "unknown" : battery + "%"));

        return out;
    }

    private static int battery(Context c) {
        try {
            Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i == null) return -1;
            int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            return level < 0 || scale <= 0 ? -1 : Math.round(level * 100f / scale);
        } catch (Exception e) {
            return -1;
        }
    }
}
