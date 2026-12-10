#!/system/bin/sh
# [overlay: guest_magisk] Runs inside the guest's mount namespace (gsi_inner.sh, before the zygote starts, so every app
# inherits the mounts). Sets up Magisk's su daemon from the binaries gsi_switch.sh unpacked from the official Magisk APK into
# /data/magisk/lib, then installs the Magisk app. Only guest data is written; nothing here touches the host's /data/adb or
# the SELinux policy (the session runs permissive, and Magisk's daemon needs no policy edit for that).
L=/data/magisk/lib
MT=/debug_ramdisk
LOG=/data/guest_magisk.log
exec >> "$LOG" 2>&1
echo "guest_magisk: $(date +%T) start"
[ -f "$L/libmagisk.so" ] || { echo "guest_magisk: no Magisk binaries in $L, nothing done"; exit 1; }

grep -q " $MT " /proc/mounts || mount -t tmpfs -o mode=0755 tmpfs "$MT" || { echo "guest_magisk: cannot mount tmpfs on $MT"; exit 1; }
if ! "$MT/magisk" -V >/dev/null 2>&1; then
    cp -f "$L/libmagisk.so" "$MT/magisk"
    cp -f "$L/libmagiskpolicy.so" "$MT/magiskpolicy"
    cp -f "$L/libmagiskinit.so" "$MT/magiskinit"
    cp -f "$L/libbusybox.so" "$MT/busybox"
fi
chmod 755 "$MT/magisk" "$MT/magiskpolicy" "$MT/magiskinit" "$MT/busybox"
# Magisk's daemon only answers a su client whose binary carries Magisk's own file label and is the very file the daemon runs
# from, so label it now and never replace these files while a daemon is running (that made every request "Accessed denied").
chcon u:object_r:magisk_file:s0 "$MT/magisk" 2>/dev/null
ln -sf magisk "$MT/su"; ln -sf magisk "$MT/resetprop"; ln -sf magiskpolicy "$MT/supolicy"

# The host's /data/adb (KernelSU, Zygisk, modules) is mounted read-only into the guest; Magisk keeps its database there.
# Give the guest its own, and never run Magisk's module stages: the host's modules are not meant for the guest.
mkdir -p /data/magisk_adb && chmod 700 /data/magisk_adb
grep -q " /data/adb ext4 " /proc/mounts || mount --bind /data/magisk_adb /data/adb

# The daemon expects these directories (Magisk's boot step normally makes them).
mkdir -p "$MT/.magisk/device" "$MT/.magisk/mirror" "$MT/.magisk/block" "$MT/.magisk/rootdir" "$MT/.magisk/modules"
chmod 755 "$MT/.magisk" "$MT/.magisk/device"
if ! "$MT/magisk" -V >/dev/null 2>&1; then
    ( cd "$MT" && ANDROID_ROOT=/system ANDROID_DATA=/data setsid ./magisk --daemon </dev/null >/dev/null 2>&1 & )
fi
n=0
while ! "$MT/magisk" -V >/dev/null 2>&1 && [ $n -lt 30 ]; do sleep 0.5; n=$((n + 1)); done
echo "guest_magisk: daemon $("$MT/magisk" -v 2>&1) (code $("$MT/magisk" -V 2>&1))"

# The guest image ships KernelSU's su in /system/xbin (a tmpfs); answer su requests with Magisk's instead. A bind mount of the
# multi-call binary works because the applet is chosen from argv[0], "su".
if [ -e /system/xbin/su ]; then
    mount --bind "$MT/magisk" /system/xbin/su && echo "guest_magisk: /system/xbin/su is now Magisk's"
else
    echo "guest_magisk: no /system/xbin/su to replace; su is only at $MT/su"
fi

# The Magisk app, once the package manager answers. Done in the background; the app asks for root through the daemon.
(
    i=0
    while [ $i -lt 300 ]; do
        if /system/bin/pm path android >/dev/null 2>&1; then
            if /system/bin/pm path com.topjohnwu.magisk >/dev/null 2>&1; then break; fi
            r=$(/system/bin/pm install -r -g /data/magisk/Magisk.apk 2>&1)
            echo "guest_magisk: pm install: $r"
            case "$r" in *Success*) break ;; esac
        fi
        i=$((i + 1)); sleep 4
    done
) </dev/null &
echo "guest_magisk: done"
