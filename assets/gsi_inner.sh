#!/system/bin/sh
# Runs inside its own mount namespace (unshare -m). Pivots into the guest rootfs
# and starts its display/zygote stack. Because it is a separate namespace, the
# host's mounts are untouched; the guest disappears when this process tree dies.
STAGE=/data/local/tmp/gsiboot
BB=${BB:-/data/adb/ksu/bin/busybox}
SHARE_MEDIA=0
[ -f "$STAGE/config.env" ] && . "$STAGE/config.env"

# The dead-man in gsi_switch.sh watches this file to decide whether the session is still
# alive. Publish our own pid from inside the session: the switch's `$!` is only valid if
# unshare execs (it does), and this makes the answer independent of that.
echo $$ > "$STAGE/takeover.pid" 2>/dev/null
# Second, independent liveness source for the dead-man. This path stops existing once we
# pivot_root, so the trap below can only clean it up from the host side; the dead-man also
# treats a missing marker plus a dead pid as death, which covers a SIGKILLed session.
: > "$STAGE/session_live" 2>/dev/null
trap 'rm -f "$STAGE/session_live" 2>/dev/null' EXIT INT TERM HUP

echo "[inner] pivot_root"
cd "$STAGE/rootfs" || exit 1
$BB mount --make-rprivate /
if ! $BB pivot_root . postinstall; then
    $BB mount --bind . . && $BB pivot_root . postinstall || { echo "[inner] FATAL: pivot_root failed"; exit 1; }
fi
$BB mount -t proc proc /proc
export PATH=/system/bin:/system/xbin
# [safety] The host's /data/adb is read-only in here (or not mounted at all), so busybox is
# taken from the copy prepare leaves in /system/xbin. Nothing in the guest needs to write
# to the phone's root directory.
[ -x "$BB" ] || { [ -x /system/xbin/busybox ] && BB=/system/xbin/busybox; }
[ -x "$BB" ] || BB=busybox

# [safety] The guest must never be able to write the phone's misc partition: when
# system_server thinks storage is broken, RecoverySystemService writes a bootloader control
# block asking the bootloader to boot recovery and wipe data. On the last session the REAL
# misc partition ended up holding "boot-recovery / --prompt_and_wipe_data / --reason=failed
# to prepare internal storage for system user", so the next reboot would have wiped the
# phone. Point that device at a scratch file in this namespace (the by-name symlink and the
# device it resolves to) so such a write can never leave the guest.
if [ -z "${GSIBOOT_KEEP_MISC:-}" ]; then
    MISC=$($BB readlink -f /dev/block/by-name/misc 2>/dev/null)
    [ -n "$MISC" ] || MISC=/dev/block/by-name/misc
    if [ -b "$MISC" ]; then
        [ -f /data/.misc_guard ] || $BB dd if=/dev/zero of=/data/.misc_guard bs=4096 count=1 seek=1023 2>/dev/null
        chmod 600 /data/.misc_guard 2>/dev/null
        if $BB mount --bind /data/.misc_guard "$MISC" 2>/dev/null; then
            echo "[inner] misc partition masked ($MISC -> scratch file); the guest cannot set a recovery/wipe command"
        else
            echo "[inner] WARNING: could not mask $MISC"
        fi
    fi
fi

# [safety 2026-10-26] /proc/sysrq-trigger, same idea. The guest's vold cannot complete its
# checkpoint requests here ("result : req_id[0], opcode[0] ret[65441]" = EOPNOTSUPP,
# thousands of times a second) and its error path panics the kernel by writing 'c' to this
# file. A panic is a WARM RESET on this MediaTek phone: the session and the temporary root
# are gone, and so is every log that would have explained it - which is why a day of
# sessions ended in mysterious resets. In this mount namespace the path is replaced by a
# scratch file, so the guest's panics land there and the host's own sysrq keeps working.
# (An LD_PRELOAD in vold was not enough: its panic path opens the file without going through
# the interposed open().)
if [ -e /proc/sysrq-trigger ]; then
    [ -f /data/.gsiboot_sysrq ] ||
        echo "gsiboot: a guest process tried to panic this kernel; absorbed here" > /data/.gsiboot_sysrq
    if $BB mount --bind /data/.gsiboot_sysrq /proc/sysrq-trigger 2>/dev/null; then
        echo "[inner] /proc/sysrq-trigger neutralised in the guest namespace (a panic writes to a scratch file)"
    else
        echo "[inner] WARNING: could not neutralise /proc/sysrq-trigger"
    fi
fi

# App processes are forked by the guest zygote and mount /data_mirror/* to get
# their private data dirs; without installd nothing else sets those up.
# /data/user/0 is a real directory (gsi_prepare.sh) and /data/data is where the app data
# lives: vold prepares the first, installd and the framework use the second, so one bind
# makes them the same tree. A symlink here makes vold's prepareUserStorage fail, which is
# what made system_server ask for a data wipe.
if [ -L /data/user/0 ]; then
    echo "[inner] WARNING: /data/user/0 is a symlink; vold cannot prepare user storage"
else
    # Fresh userdata: the directory may not exist yet. Without the bind, apps cannot find their data.
    mkdir -p /data/user/0 /data/data
    $BB mount --bind /data/data /data/user/0 2>/dev/null || echo "[inner] WARNING: could not bind /data/data over /data/user/0"
    echo "[inner] /data/user/0 -> /data/data bound"
fi
$BB mount -t tmpfs tmpfs /data_mirror 2>/dev/null
mkdir -p /data_mirror/data_de/null/0 /data_mirror/data_ce/null/0 /data_mirror/cur_profiles /data_mirror/ref_profiles
chmod -R 777 /data_mirror
$BB mount --bind /data/user_de/0 /data_mirror/data_de/null/0
$BB mount --bind /data/user/0 /data_mirror/data_ce/null/0
$BB mount --bind /data/misc/profiles/cur /data_mirror/cur_profiles
$BB mount --bind /data/misc/profiles/ref /data_mirror/ref_profiles

# Emulated storage comes from the guest's own userdata image unless SHARE_MEDIA=1.
mkdir -p /data/media/0/Android /data/media/0/Download /data/media/0/DCIM \
    /data/media/0/Pictures/Screenshots /data/media/0/Documents
chown -R 1023:1023 /data/media 2>/dev/null
chmod -R 777 /data/media 2>/dev/null
$BB mount -t tmpfs tmpfs /storage
mkdir -p /storage/emulated/0
$BB mount --bind /data/media/0 /storage/emulated/0
# The per-app storage views vold normally builds. Zygote binds one of them over /storage
# in every app process: /mnt/user for ordinary apps, /mnt/installer for apps with
# installer access (Galaxy Store, SCPM), /mnt/androidwritable for apps that may write
# Android/ and /mnt/pass_through for MediaProvider. A missing view aborts the app inside zygote ("Failed to mount
# /mnt/installer/0 to /storage"), and Android then also kills every app that uses its
# provider (the launcher and the keyboard use SCPM's). In each view, emulated is
# /data/media, so emulated/0 is user 0's storage.
# /mnt here is the host's own tree (gsi_prepare.sh rbinds it), and the guest vold
# deletes "stale" entries under these directories at startup, which removed them from
# the host as well. Give each its own tmpfs in this namespace first; the host's stay
# as they are.
# Zygote opens /mnt/expand (adopted storage) for every app it forks and aborts itself when it
# is missing ("Failed to opendir /mnt/expand"), which restarts the zygote in a loop.
mkdir -p /mnt/expand
# Samsung's vold mounts the emulated (internal) volume under /mnt/runtime/<view>/emulated and does a
# plain, non-recursive mkdir: without these parents the volume stays UNMOUNTABLE, the primary storage
# does not exist for MediaProvider ("Volume external_primary not found"), and Gallery, Music, the
# sound picker and every app that saves to shared storage fail.
mkdir -p /mnt/runtime/default /mnt/runtime/read /mnt/runtime/write /mnt/runtime/full
for v in user installer androidwritable pass_through; do
    # The host's vold creates these at boot; an earlier GsiBoot version let the guest vold
    # delete them from the shared tree, so recreate the (empty) mount point if needed.
    mkdir -p /mnt/$v
    $BB mount -t tmpfs tmpfs /mnt/$v
    mkdir -p /mnt/$v/0/emulated /mnt/$v/0/self
    $BB mount --bind /data/media /mnt/$v/0/emulated
    ln -sf /storage/emulated/0 /mnt/$v/0/self/primary
done
# The guest vold starts later and clears entries under these directories; on some boots that
# removed /mnt/installer/0 and every app that needs it aborted in zygote ("Failed to mount
# /mnt/installer/0 to /storage"), leaving the screen on the logo. Put the views back at once
# whenever one disappears. (Its subshell carries the gsi_inner.sh command line, so
# gsi_return.sh stops it.)
( while true; do
    [ -d /mnt/expand ] || mkdir -p /mnt/expand
    for v in user installer androidwritable pass_through; do
        grep -q " /mnt/$v/0/emulated " /proc/mounts && [ -d /mnt/$v/0/self ] && continue
        mkdir -p /mnt/$v/0/emulated /mnt/$v/0/self
        grep -q " /mnt/$v/0/emulated " /proc/mounts || $BB mount --bind /data/media /mnt/$v/0/emulated
        ln -sf /storage/emulated/0 /mnt/$v/0/self/primary
    done
    sleep 0.5
done ) &

echo "[inner] su check: $(su -c id 2>&1 | head -n 1)"

# Processes that link libandroid_runtime (zygote, bootanimation, the probe) need the
# compareData bridge when the host's libbinder is in use. It is passed to each of them
# explicitly: exporting it here for every command broke the script right after pivot.
PRE=/system/lib64/libgsiboot_compat.so
[ -f "$PRE" ] || PRE=

# Overlay library (see common.sh): OVERLAYS is the comma-separated list chosen in the app,
# unset meaning everything. The compat shim reads the same list from GSIBOOT_FIXES to switch
# its individual fixes, so every process started with LD_PRELOAD (and the zygote tree, via
# /data/zygote_env below) gets it.
ov_on() {
    [ -z "${OVERLAYS+x}" ] && return 0
    case ",$OVERLAYS," in *",$1,"*) return 0 ;; esac
    return 1
}
[ -n "${OVERLAYS+x}" ] && export GSIBOOT_FIXES="$OVERLAYS"
echo "[inner] overlays: ${OVERLAYS-all (OVERLAYS not set)}"

# [overlay: lock_repair] One UI 9's LockSettings keeps a protector's .secdis/.spblob in
# /data/sec_backup_de/0/spblob and reads them from /data/system_de/0/spblob too; something removes the
# second folder after boot, LockSettings caches the miss ("secdiscardable file not found"), user 0
# never unlocks and every app that needs credential-protected storage (Galaxy Themes, the setup
# wizard, the launcher) crashes. Make both paths the same directory (a bind mount), so neither
# can go missing on its own, and keep a third copy outside both for gsi_prepare.sh to restore from.
if ov_on lock_repair; then
    KEEP=/data/gsiboot_spblob_keep
    mkdir -p /data/system_de/0/spblob /data/sec_backup_de/0/spblob "$KEEP"
    for f in /data/system_de/0/spblob/* /data/sec_backup_de/0/spblob/* "$KEEP"/*; do
        [ -f "$f" ] || continue
        [ -e "/data/sec_backup_de/0/spblob/${f##*/}" ] || cp -p "$f" /data/sec_backup_de/0/spblob/ 2>/dev/null
    done
    $BB chown -R 1000:1000 /data/sec_backup_de/0/spblob 2>/dev/null
    chmod 0700 /data/sec_backup_de/0/spblob /data/system_de/0/spblob 2>/dev/null
    $BB mount --bind /data/sec_backup_de/0/spblob /data/system_de/0/spblob 2>/dev/null         && echo "[inner] lock_repair: system_de/0/spblob is now the same directory as sec_backup_de/0/spblob"         || echo "[inner] lock_repair: bind mount of spblob failed"
    # keep the third copy current (a new protector appears after the first boot)
    ( while true; do
        for f in /data/sec_backup_de/0/spblob/*; do
            [ -f "$f" ] && [ ! -e "$KEEP/${f##*/}" ] && cp -p "$f" "$KEEP/" 2>/dev/null
        done
        sleep 5
    done ) &
fi
# [overlay: haptic_std] The image's Samsung feature file (made for the phone the image was built on) says haptics run on a DC motor
# (SEC_FLOATING_FEATURE_AUDIO_SUPPORT_DC_MOTOR_HAPTIC_FEEDBACK=TRUE). Samsung's vibrator service then plays everything through its own
# path and reports "mIsHapticSupported = false" on a host without that hardware: every vibration, even a plain 300 ms one, ends as
# "ignored_error_dispatching" while the host's standard vibrator HAL answers a direct call without any error. Show the guest a copy of the
# file with the flag off (the image itself is not touched; the copy lives in the guest data and is bind-mounted before the zygote starts).
if ov_on haptic_std; then
    f=/system/etc/floating_feature.xml
    if [ -f "$f" ] && grep -q 'SEC_FLOATING_FEATURE_AUDIO_SUPPORT_DC_MOTOR_HAPTIC_FEEDBACK>TRUE' "$f"; then
        sed 's#\(SEC_FLOATING_FEATURE_AUDIO_SUPPORT_DC_MOTOR_HAPTIC_FEEDBACK>\)TRUE#\1FALSE#' "$f" > /data/floating_feature.xml
        chmod 644 /data/floating_feature.xml
        $BB chcon u:object_r:system_file:s0 /data/floating_feature.xml 2>/dev/null
        if $BB mount --bind /data/floating_feature.xml "$f" 2>/dev/null; then
            echo "[inner] haptic_std: DC motor haptic flag turned off in floating_feature.xml"
        else
            echo "[inner] haptic_std: could not bind the edited feature file"
        fi
    else
        echo "[inner] haptic_std: nothing to change"
    fi
fi
# [overlay: drop_device_rro] The image ships a static framework overlay generated for the phone it was built on (a Galaxy S23, "dm1q":
# status bar 98 px tall, 54 px corner padding, camera margins, brightness curves, power profile). On any other panel the status bar is
# far too tall, so its icons look small and sit low. A static overlay cannot be disabled at run time, so hide the file from the package
# manager with an empty file; the host's own vendor overlays and the framework defaults apply instead.
if ov_on drop_device_rro; then
    for f in /system/product/overlay/framework-res__*__auto_generated_rro_product.apk; do
        [ -f "$f" ] || continue
        if $BB mount --bind /dev/null "$f" 2>/dev/null; then
            echo "[inner] drop_device_rro: $f hidden"
        else
            echo "[inner] drop_device_rro: could not hide $f"
        fi
    done
fi
# [overlay: preinstall_apps] Mount the staged apps over the system app folders (see gsi_prepare.sh) so the
# package manager finds them as built-in privileged apps on its first scan. Overlayfs: the read-only system
# image is the lower layer, the apps live in the guest data (the upper layer).
if ov_on preinstall_apps || ov_on art_compile; then
    for pair in "/system/product/priv-app:product_priv-app" "/system/priv-app:priv-app" "/system/system_ext/priv-app:system_ext_priv-app"; do
        lower=${pair%%:*}; part=${pair##*:}
        [ -d "/data/preinstall_up/$part" ] || continue
        mkdir -p "/data/preinstall_wk/$part"
        if $BB mount -t overlay overlay -o "lowerdir=$lower,upperdir=/data/preinstall_up/$part,workdir=/data/preinstall_wk/$part" "$lower" 2>/dev/null; then
            echo "[inner] preinstall_apps: $part overlaid on $lower: $(ls /data/preinstall_up/$part)"
        else
            echo "[inner] preinstall_apps: overlay on $lower failed"
        fi
    done
fi

echo "[inner] cgroup v2 visible: $($BB ls /sys/fs/cgroup 2>/dev/null | $BB wc -l) entries"

echo "[inner] guest-owned apex list and linker config"
# The rbind'ed host /linkerconfig and /apex/apex-info-list.xml describe the HOST's
# libraries (a different Android). Using them made the guest's SurfaceFlinger fail
# to find its EGL driver and zygote crash in libstatspull's static initialiser.
# Build both from what is actually mounted here. This namespace is private, so the
# host's own /linkerconfig is untouched.
HOSTLOG=/postinstall/data/local/tmp/gsiboot
/data/apexinfo > /apex/apex-info-list.xml 2> $HOSTLOG/apexinfo.log
chmod 644 /apex/apex-info-list.xml
echo "[inner] apex-info entries: $(grep -c '<apex-info ' /apex/apex-info-list.xml)"
$BB mount -t tmpfs tmpfs /linkerconfig
mkdir -p /linkerconfig/default
LC=/apex/com.android.runtime/bin/linkerconfig
if [ -x "$LC" ]; then
    "$LC" --target /linkerconfig/default > $HOSTLOG/linkerconfig.log 2>&1
    echo "[inner] linkerconfig exit $?"
else
    echo "[inner] WARNING: $LC missing"
fi
[ -s /linkerconfig/default/ld.config.txt ] || echo "#" > /linkerconfig/default/ld.config.txt
$BB mount --rbind /linkerconfig/default /linkerconfig
echo "[inner] ld.config.txt: $(wc -c < /linkerconfig/ld.config.txt) bytes"

echo "[inner] EGL diagnostics"
# Off by default: these probes call 'service list', which asks every registered service for its
# interface descriptor and hangs for good on a host service that never answers (HyperOS fdpp).
if [ "${GSIBOOT_DIAG:-0}" = 1 ]; then
{
    echo "--- what the guest's getprop can read"
    for p in ro.hardware.egl ro.board.platform persist.graphics.egl ro.hardware ro.build.version.sdk ro.vendor.build.version.release ro.product.board; do
        echo "$p=[$(getprop $p)]"
    done
    echo "--- /dev/__properties__"
    ls -lZ /dev/__properties__ 2>&1 | head -n 12
    echo "--- linker config: dir mapping and sphal"
    grep -n -E '^dir\.|^namespace\.sphal\.(search|permitted)\.paths' /linkerconfig/ld.config.txt | head -n 30
    echo "--- vendor egl files"
    ls -la /vendor/lib64/egl 2>&1 | head -n 12
    echo "--- binder devices as the guest sees them"
    ls -la /dev/binder /dev/hwbinder /dev/vndbinder 2>&1
    ls -la /dev/binderfs 2>&1 | head -n 12
    grep binder /proc/mounts 2>&1
    echo "--- guest 'service' tool (talks to the host servicemanager)"
    /system/bin/service list 2>&1 | head -n 8
    /system/bin/service check android.hardware.graphics.composer3.IComposer/default 2>&1
    /system/bin/service check android.hardware.graphics.allocator.IAllocator/default 2>&1
    echo "--- same query under other SELinux contexts (does servicemanager filter by caller domain?)"
    which runcon 2>&1
    for ctx in surfaceflinger system_server init shell platform_app hal_graphics_composer_default; do
        printf '%s: ' "$ctx"
        runcon u:r:$ctx:s0 /system/bin/service list 2>&1 | head -n 1
    done
    echo "--- host's own (Android 17) 'service' tool, run from inside the guest namespace"
    # /postinstall is the old root. If this also says 0, the guest's mounts are the
    # problem; if it says hundreds, the Android 15 libbinder cannot talk to the
    # Android 17 servicemanager.
    $BB chroot /postinstall /system/bin/service list 2>&1 | head -n 1
    $BB chroot /postinstall /system/bin/service check android.hardware.graphics.composer3.IComposer/default 2>&1 | head -n 1
    echo "--- binder traffic of ONE guest (Android 15) 'service list' call, by pid"
    sh -c 'echo $$ > /data/svc.pid; exec /system/bin/service list' > /dev/null 2>&1
    P=$(cat /data/svc.pid)
    echo "pid=$P"
    BL=/dev/binderfs/binder_logs
    grep -E " (from|to) $P:" $BL/transaction_log 2>&1 | head -n 24
    echo "[failed]"; grep -E " (from|to) $P:" $BL/failed_transaction_log 2>&1 | head -n 12
    echo "--- Android 15 'service check' of the composer, by pid"
    sh -c 'echo $$ > /data/svc.pid; exec /system/bin/service check android.hardware.graphics.composer3.IComposer/default' 2>&1
    PC=$(cat /data/svc.pid)
    echo "pid=$PC"
    grep -E " (from|to) $PC:" $BL/transaction_log 2>&1 | head -n 12
    echo "--- SELinux context of an Android 15 vs Android 17 process (is the caller domain the same?)"
    sh -c '/system/bin/toybox sleep 2 & P=$!; sleep 0.3; echo "guest(A15) child ctx: $(cat /proc/$P/attr/current)"; wait'
    $BB chroot /postinstall /system/bin/sh -c '/system/bin/toybox sleep 2 & P=$!; sleep 0.3; echo "host(A17)  child ctx: $(cat /proc/$P/attr/current)"; wait'
    echo "--- same for the Android 17 tool (chroot /postinstall) for comparison"
    $BB chroot /postinstall /system/bin/sh -c 'echo $$ > /data/svc17.pid; exec /system/bin/service list' > /dev/null 2>&1
    P17=$(cat /postinstall/data/svc17.pid 2>/dev/null)
    echo "pid=$P17"
    grep -E " (from|to) $P17:" $BL/transaction_log 2>&1 | head -n 24
    echo "--- host servicemanager processes visible here"
    ps -A -o PID,NAME 2>&1 | grep -E "servicemanager|composer|allocator"
    echo "--- who am I"
    id; cat /proc/self/attr/current 2>&1; echo; getenforce 2>&1
} > $HOSTLOG/egl_probe.log 2>&1
fi
# Probe the vendor graphics libraries through the sphal namespace. A read-only
# file in the image is shadowed by a bind mount so the probe runs from
# /system/bin and lands in the same linker section as surfaceflinger.
if [ -x /data/sphalprobe ]; then
    $BB mount --bind /data/sphalprobe /system/bin/screenrecord 2>/dev/null
    /system/bin/screenrecord > $HOSTLOG/sphal_probe.log 2>&1
    echo "[inner] sphal probe: $(grep -c ': OK' $HOSTLOG/sphal_probe.log) ok, $(grep -c ': FAIL' $HOSTLOG/sphal_probe.log) failed"
fi

echo "[inner] display stack"
# SurfaceFlinger's real diagnostics: keep the first 2 MB on the host side
# (/postinstall is the old root) so a failed start can be diagnosed.
( LD_PRELOAD=$PRE /system/bin/surfaceflinger 2>&1 | head -c 2000000 > $HOSTLOG/sf.log ) &
sleep 2
if [ -z "$(pidof surfaceflinger)" ]; then
    echo "[inner] WARNING: surfaceflinger is not running; see sf.log"
    head -n 20 $HOSTLOG/sf.log
fi
setprop service.bootanim.exit 0
LD_PRELOAD=$PRE /system/bin/bootanimation > /data/anim.log 2>&1 &
sleep 1
# With the compat shim, like installd: this vold's checkpoint requests never succeed in a
# guest ("result : req_id[0], opcode[0] ret[65441]" = EOPNOTSUPP, thousands of times a
# second), and its error path panics the kernel by writing 'c' to /proc/sysrq-trigger. On
# this phone a panic is a WARM RESET: the session and the temporary root are gone, and the
# guest log dies with it, which is why nothing explained the resets for a day. The shim
# refuses that open (and reboot(2)) and logs who asked.
LD_PRELOAD=$PRE /system/bin/vold --blkid_context=u:r:blkid:s0 --blkid_untrusted_context=u:r:blkid_untrusted:s0 \
    --fsck_context=u:r:fsck:s0 --fsck_untrusted_context=u:r:fsck_untrusted:s0 > /data/vold.log 2>&1 &
# [overlay: vold_checkpoint] The guest's own vold answers the end-of-boot commitChanges() with
# "commitChanges called before needsCheckpoint/prepareCheckpoint" unless needsCheckpoint() was asked
# first, and system_server then reboots the "device" ("Checkpoint commit failed"). The reboot can never
# happen here, so the watchdog killed system_server about a minute later. Ask vold once, repeatedly
# until its own instance has answered (the shared servicemanager may still point at the host's).
if ov_on vold_checkpoint; then
    # It has to last as long as the boot does: a first boot on a fresh userdata optimises every package
    # (17 minutes on a Redmi 14C), and the commit comes after that, long after a 60 s window had closed.
    ( n=0; while [ $n -lt 900 ]; do
        r=$(/system/bin/vdc checkpoint needsCheckpoint 2>&1 | tail -n 1)
        { [ $n -lt 5 ] || [ $((n % 30)) -eq 0 ]; } && echo "$(date +%T) n=$n $r" >> /data/vdc_checkpoint.log
        n=$((n + 1)); sleep 2
      done ) &
fi
sleep 1
# The guest's own installd. Otherwise the guest's PackageManagerService reaches the
# host's Android 17 installd through the shared servicemanager: every call fails
# ("ParcelFormatException: Not enough data"), no app data is prepared, apps crash-loop,
# and the host daemon is asked to create and destroy app data. Running here, it only
# sees the guest's /data. svckeep (gsi_switch.sh) holds the host's registration and
# gsi_return.sh puts it back.
mkdir -p /data/misc/installd /data/misc/profiles/cur /data/misc/profiles/ref
# With the compat shim: app data labelling must not be fatal (see compat_preload.c).
# The guest's installd must own the shared name "installd" for the whole session. If it
# never comes up, the guest's package reconcile (which DELETES every app data directory
# whose package it does not know) is served by the HOST's installd, whose paths are the
# host's real /data - that is how host app data was destroyed. Retry, then give up
# loudly instead of booting without it.
i=0
while [ $i -lt 3 ]; do
    LD_PRELOAD=$PRE /system/bin/installd > /data/installd.log 2>&1 &
    INSTALLD_PID=$!
    sleep 2
    if kill -0 "$INSTALLD_PID" 2>/dev/null && /system/bin/service check installd 2>/dev/null | grep -q found; then
        echo "[inner] installd pid $INSTALLD_PID owns the installd name"
        break
    fi
    echo "[inner] installd attempt $((i+1)) failed: $(tr '\n' ' ' < /data/installd.log | tail -c 300)"
    i=$((i + 1))
    sleep 1
done
if [ "$i" -ge 3 ]; then
    echo "[inner] FATAL: the guest's installd cannot run; aborting this boot (the host's installd would answer for the guest)"
    exit 1
fi
# [overlay: coloros_daemons] The daemons this image's framework waits on. They are
# ordinary services of /system_ext/etc/init/*.rc that init would start, and nothing else
# starts them here: without them system_server's main thread blocks ~5 s per lookup and
# the watchdog kills it after 72 s ("Blocked in handler on main thread"), and audioserver
# never registers IAudioPolicyService ("retrieved: 0x0"). Run as root, like their rc files
# say (mmlistservice/atlasservice class main, cotad -> aidl/cotaservice, oplus_defrag ->
# aidl/DefragService). Restart them as init would.
# [overlay: coloros_daemons]
if ov_on coloros_daemons; then
    mkdir -p /data/cota 2>/dev/null; chown root:cache /data/cota 2>/dev/null; chmod 770 /data/cota 2>/dev/null
    for d in mmlistservice atlasservice; do
        [ -x "/system_ext/bin/$d" ] || continue
        ( while true; do LD_PRELOAD=$PRE /system_ext/bin/$d >> /data/$d.log 2>&1; sleep 1; done ) &
    done
    # cotad serves android.cotaservice.ICotaService (interface aidl cotaservice in its rc)
    if [ -x /system_ext/bin/cotad ]; then
        ( while true; do LD_PRELOAD=$PRE /system_ext/bin/cotad >> /data/cotad.log 2>&1; sleep 2; done ) &
    fi
    # oplus_defrag serves DefragService + CompressScanService; it is oneshot/disabled in
    # the rc (started by a property), so start it ourselves. Do NOT keep restarting it: its
    # scan forks app_process DefragWrapper, which aborts about 3 s in ("Unable to find class
    # com/oplus/media/OplusBitmapChecker") and takes oplus_defrag down with it. Restarting it
    # forever spawned a JVM, a SIGABRT and a fresh tombstone every 3 s - a CPU- and
    # log-burning loop that also made the host's MIUI crash reporter restart over and over
    # (each of its restarts read a new-format tombstone, threw NumberFormatException and died,
    # ~100 times in 90 s). Two attempts are enough for the AIDL name to be served once.
    for p in /system/system_ext/bin/oplus_defrag /system_ext/bin/oplus_defrag; do
        [ -x "$p" ] || continue
        ( att=1
          while [ $att -le 2 ]; do
              LD_PRELOAD=$PRE "$p" >> /data/oplus_defrag.log 2>&1 &
              dp=$!
              sleep 6
              if kill -0 "$dp" 2>/dev/null; then
                  echo "[inner] oplus_defrag running (pid $dp)"
                  break
              fi
              echo "[inner] oplus_defrag exited (attempt $att); see /data/oplus_defrag.log"
              att=$((att + 1))
              sleep 4
          done
          [ $att -gt 2 ] && echo "[inner] oplus_defrag keeps exiting here; leaving it stopped for this session" ) &
        break
    done
    echo "[inner] coloros daemons started"
fi

# [crash visibility] The guest runs no init, so the image's tombstoned is never
# started. When the guest's system_server hits a native crash, debuggerd cannot
# reach tombstoned, the "Fatal signal" report and the tombstone are both lost and
# the process simply vanishes - the silent 5-20s death seen in every run so far.
# Start it like init would, before the zygote. It binds /dev/socket/tombstoned
# itself; if that name is already taken (shared /dev), it exits and nothing is lost.
if [ -x /system/bin/tombstoned ]; then
    # init normally creates these; without them tombstoned starts and dies on
    # "fcntl(-1, F_GETFL)" without ever writing a dump.
    mkdir -p /data/tombstones && chmod 0771 /data/tombstones && chown root system /data/tombstones
    mkdir -p /data/system/dropbox && chmod 0770 /data/system/dropbox
    /system/bin/tombstoned >> /data/tombstoned.log 2>&1 &
    echo "[inner] tombstoned started (pid $!)"
fi
# Daemon starter: restart-on-exit loop, one function so every daemon logs the same way and
# stays in this shell's session (gsi_return.sh kills the whole session at the end, which is
# what keeps a leftover guest process from surviving a session - a survivor later hit a
# kernel BUG in the seccomp path and hard-rebooted the phone).
guest_daemon() {  # guest_daemon <logname> <binary>
    ( while true; do LD_PRELOAD=$PRE $2 >> /data/$1.log 2>&1; sleep 1; done ) </dev/null >/dev/null 2>&1 &
}
# The host wificond is stopped by the switch script; the guest's registers its
# own IWificond against the host's vendor wifi HAL.
# Restarted whenever it exits: init would do that, and without wificond Wi-Fi stays dead until
# the next boot of the guest (the "Wi-Fi sometimes does not work" case).
guest_daemon wificond /system/bin/wificond
# The guest's own audioserver (the host's is stopped by gsi_switch.sh, see there).
# It is an Android 15 binary on the host's libbinder, so it needs the compat shim.
# Restart it whenever it exits, as init would: audioserver exits on purpose when the
# vendor audio HAL restarts, and without it every audio call in the guest (AudioService,
# then SystemUI and the launcher) hangs.
# [overlay: audio] gsi_switch.sh may have found that the host's audioserver cannot be
# held down on this device (its rc and the MTK audio HAL restart each other once a
# second, and every bounce kills the guest's audioserver); it then leaves the host
# stack alone and this loop must not start (the guest will use the host's).
if ov_on audio; then
    if [ -f "$STAGE/audio_host_fallback" ]; then
        echo "[inner] audio: host stack left running (rc restart loop), guest audioserver not started"
    else
        # Samsung's audioserver aborts on the first playback ("Failed to load XML effect
        # configuration") unless an audio_effects_sec.xml exists in /odm/etc, /vendor/etc/audio,
        # /vendor/etc or /system/etc. Samsung's vendor partition ships it; this phone's does not,
        # and every one of those directories is read-only. Overlay /odm/etc with a writable layer
        # in the guest data and add a minimal one (no vendor effects: the plain AOSP set from
        # /system/etc/audio_effects.xml still applies).
        mkdir -p /data/odm_etc_up /data/odm_etc_wk
        if $BB mount -t overlay overlay -o lowerdir=/odm/etc,upperdir=/data/odm_etc_up,workdir=/data/odm_etc_wk /odm/etc 2>/dev/null; then
            cat > /odm/etc/audio_effects_sec.xml <<'AFXEOF'
<?xml version="1.0" encoding="UTF-8"?>
<audio_effects_conf version="2.0" xmlns="http://schemas.android.com/audio/audio_effects_conf/v2_0">
    <libraries>
    </libraries>
    <effects>
    </effects>
</audio_effects_conf>
AFXEOF
            chmod 644 /odm/etc/audio_effects_sec.xml
            echo "[inner] audio: stand-in audio_effects_sec.xml in an /odm/etc overlay"
        else
            echo "[inner] audio: overlay mount on /odm/etc failed; the guest audioserver will abort on first playback"
        fi
        guest_daemon audioserver /system/bin/audioserver
    fi
fi
# The guest's own cameraserver (the host's is stopped by gsi_switch.sh), restarted the
# same way when it exits. [overlay: camera]
if ov_on camera; then
    guest_daemon cameraserver /system/bin/cameraserver
fi
# The guest's own mediaserver (media.player, media.resource_manager, ...): the host's is stopped by gsi_switch.sh.
# [overlay: own_mediaserver]
if ov_on own_mediaserver; then
    if [ -x /system/bin/mediaserver ]; then guest_daemon mediaserver /system/bin/mediaserver; else guest_daemon mediaserver /system/bin/mediaserver64; fi
fi
# idmap2d builds the resource maps OverlayManagerService needs; init would start it on
# demand. Without it no resource overlay applies in the guest (navigation mode, Samsung
# theming, vendor config overlays), and switching to gesture navigation does nothing.
# It is lazy and exits when idle, so restart it the same way. [overlay: idmap]
if ov_on idmap; then
    mkdir -p /data/resource-cache && chmod 771 /data/resource-cache
    guest_daemon idmap2d /system/bin/idmap2d
fi
sleep 1
# Run the helper loop (app data dirs + routing) detached from this shell.
if [ -x /system/bin/setsid ]; then
    setsid /system/bin/sh /data/local/tmp/guest_helpers.sh loop < /dev/null > /dev/null 2>&1 &
else
    /system/bin/sh /data/local/tmp/guest_helpers.sh loop < /dev/null > /dev/null 2>&1 &
fi

echo "[inner] deriving classpaths from the image's own APEXes"
# This is what lets any GSI work, not just one Android version: the image's
# sdkext apex knows the BOOTCLASSPATH / SYSTEMSERVERCLASSPATH for itself.
rm -f /data/zygote_env /data/system/environ/classpath
mkdir -p /data/system/environ
DC=/apex/com.android.sdkext/bin/derive_classpath
if [ -x "$DC" ]; then
    "$DC" /data/system/environ/classpath > /data/derive_classpath.log 2>&1
    # init-style "export NAME value" lines -> NAME=value for the launcher
    sed -n 's/^export \([A-Za-z0-9_]*\) \(.*\)$/\1=\2/p' /data/system/environ/classpath > /data/zygote_env
fi
# derive_classpath drops entries it thinks are too new for this OS (the Samsung shell
# module declares min_sdk_version "35" and was left out of BOOTCLASSPATH, so
# SystemServiceRegistry died on com.samsung.android.shell.ShellFrameworkInitializer).
# Every APEX that came from the image is ours to trust: add any jar it declares that the
# derived lists are missing. Host-bound APEXes are deliberately not touched.
add_cp() {
    var=$1; jar=$2
    grep -q "^$var=" /data/zygote_env || return
    case ":$(sed -n "s/^$var=//p" /data/zygote_env):" in *":$jar:"*) return ;; esac
    sed -i "s#^\($var=.*\)\$#\1:$jar#" /data/zygote_env
    echo "[inner] classpath: added $jar to $var"
}
# Off by default: on the last run derive_classpath already had the shell jar, and this
# top-up added newer-than-guest jars (framework-ranging, conscrypt-nsc) and moved
# standalone service jars into SYSTEMSERVERCLASSPATH. Enable with CLASSPATH_TOPUP=1
# in config.env when a module really is missing.
for nf in $HOSTLOG/apex_cache/*.name; do
    [ "${CLASSPATH_TOPUP:-0}" = 1 ] || break
    [ -f "$nf" ] || continue
    ax=$(cat "$nf")
    d=/apex/$ax/etc/classpaths
    [ -d "$d" ] || continue
    for jar in $(grep -a -o '/apex/[A-Za-z0-9._/-]*\.jar' $d/bootclasspath.pb 2>/dev/null); do
        add_cp BOOTCLASSPATH "$jar"
    done
    for jar in $(grep -a -o '/apex/[A-Za-z0-9._/-]*\.jar' $d/systemserverclasspath.pb 2>/dev/null); do
        add_cp SYSTEMSERVERCLASSPATH "$jar"
    done
    for jar in $(grep -a -o '/apex/[A-Za-z0-9._/-]*\.jar' $d/standalone-systemserverclasspath.pb 2>/dev/null); do
        add_cp STANDALONE_SYSTEMSERVER_JARS "$jar"
    done
done

# Which jars on the derived classpaths do not exist here? A missing or wrong-version
# jar is a NoClassDefFoundError in zygote ("Class not found using the boot class loader").
{
    cp /data/zygote_env $HOSTLOG/zygote_env.txt 2>/dev/null
    sed -n 's/^\([A-Z0-9_]*\)=\(.*\)$/\1 \2/p' /data/zygote_env | while read -r var val; do
        echo "== $var"
        old_ifs=$IFS; IFS=:
        for j in $val; do
            if [ -e "$j" ]; then echo "ok      $j"; else echo "MISSING $j"; fi
        done
        IFS=$old_ifs
    done
} > $HOSTLOG/classpath_check.log 2>&1
echo "[inner] classpath jars missing: $(grep -c '^MISSING' $HOSTLOG/classpath_check.log)"
# With the host's libbinder in the guest, Android 15 code still imports the old spelling
# of Parcel::compareData; bridge it for zygote (and everything forked from it).
if [ -f /system/lib64/libgsiboot_compat.so ]; then
    echo "LD_PRELOAD=/system/lib64/libgsiboot_compat.so" >> /data/zygote_env
    [ -n "${OVERLAYS+x}" ] && echo "GSIBOOT_FIXES=$OVERLAYS" >> /data/zygote_env
if [ -s /data/host_weaver_slots ]; then
    echo "GSIBOOT_HOST_WEAVER_SLOTS=$(cat /data/host_weaver_slots)" >> /data/zygote_env
fi
fi
if [ ! -s /data/zygote_env ]; then
    echo "[inner] WARNING: derive_classpath produced nothing (see /data/derive_classpath.log)"
fi

# Load the framework's classes through reflection with the zygote's exact classpath. A
# failure here names the missing class, which the zygote's own error does not.
if [ -f /data/probe.dex ]; then
    echo "[inner] class probe"
    (
        export ANDROID_ROOT=/system ANDROID_DATA=/data ANDROID_STORAGE=/storage \
               ANDROID_ART_ROOT=/apex/com.android.art ANDROID_I18N_ROOT=/apex/com.android.i18n \
               ANDROID_TZDATA_ROOT=/apex/com.android.tzdata EXTERNAL_STORAGE=/sdcard
        eval "$(sed 's/^/export /' /data/zygote_env)"
        CLASSPATH=/data/probe.dex timeout 90 /system/bin/app_process64 /system/bin ProbeMain
    ) > $HOSTLOG/classprobe.log 2>&1
    echo "[inner] class probe done: $(grep -c '^FAIL' $HOSTLOG/classprobe.log) failed"
fi

# The host's apexd exits after boot and registers no apexservice, but system_server needs
# one. Serve the guest's APEX list from a stand-in; like sphalprobe it is bound over a
# system binary so it runs in the system linker namespace. The service dies with the guest.
# [overlay: fake_services] placeholder binders for vendor HALs this phone lacks (assets/fake_services.txt)
rm -f /data/fake_services.txt
if ov_on fake_services && [ -f /data/fake_services.src ]; then
    cp /data/fake_services.src /data/fake_services.txt
fi
if [ -x /data/apexfake ]; then
    # Bound over a tool the guest never runs, so it starts in the system linker namespace.
    # It used to replace /system/bin/screencap, which then hung for every screenshot.
    $BB mount --bind /data/apexfake /system/bin/dmabuf_dump 2>/dev/null
    /system/bin/dmabuf_dump > $HOSTLOG/apexfake.log 2>&1 &
    i=0
    while [ $i -lt 20 ] && ! grep -q 'addService(apexservice)' $HOSTLOG/apexfake.log 2>/dev/null; do sleep 0.2; i=$((i + 1)); done
    echo "[inner] apexfake: $(tr '\n' ' ' < $HOSTLOG/apexfake.log)"
fi

# [overlay: aconfig_storage] Feature-flag storage (aconfig). The guest has no init, so nothing builds
# /metadata/aconfig for ITS flags; the host's copy only knows the host's packages and every lookup
# of a newer flag fails ("package android.permission.flags cannot be found"), which kills
# system_server. Give the guest a private /metadata (the host's stays untouched) and run the
# image's own aconfig initialisers into it.
if ov_on aconfig_storage; then
    mkdir -p /data/guest_metadata /metadata
    $BB mount --bind /data/guest_metadata /metadata
    mkdir -p /metadata/aconfig/flags /metadata/aconfig/maps /metadata/aconfig/boot
    chmod 0775 /metadata/aconfig /metadata/aconfig/maps /metadata/aconfig/boot; chmod 0770 /metadata/aconfig/flags
    [ -x /system/bin/aconfigd-system ] && {
        /system/bin/aconfigd-system early-platform-init > /data/aconfigd.log 2>&1
        /system/bin/aconfigd-system platform-init >> /data/aconfigd.log 2>&1
    }
    if [ -x /apex/com.android.configinfrastructure/bin/aconfigd-mainline ]; then
        /apex/com.android.configinfrastructure/bin/aconfigd-mainline bootstrap-init >> /data/aconfigd.log 2>&1
        /apex/com.android.configinfrastructure/bin/aconfigd-mainline init >> /data/aconfigd.log 2>&1
    fi
    chown -R 1000:1000 /metadata/aconfig 2>/dev/null
    echo "[inner] aconfig storage: $(ls /metadata/aconfig/maps 2>/dev/null | wc -l) maps; log in aconfigd.log"
fi

# Detach the old (host) root before any app runs. Under /postinstall the host's real
# /data is visible, and guest apps share uid numbers with unrelated host apps: a guest
# app with uid 10150 could otherwise read the host app data owned by 10150 (SELinux is
# permissive for the session). Only the GsiBoot stage directory stays reachable, in a
# root-only directory, for the logs; files already open there keep working.
mkdir -p /data/.gsiboot_host && chmod 700 /data/.gsiboot_host
$BB mount --bind "$HOSTLOG" /data/.gsiboot_host && HOSTLOG=/data/.gsiboot_host
if $BB umount -l /postinstall; then
    echo "[inner] host root detached from the guest"
else
    echo "[inner] WARNING: could not detach /postinstall; host /data stays visible to the guest"
fi

rm -f /dev/socket/zygote /dev/socket/usap_pool_primary
# NO logcat recorder here (removed 2026-10-27). Two of these ran at once and each buffered its
# backlog in RAM when the writer could not keep up with a flooding guest: the guest-side one
# alone reached 7.1 GB RSS (4.6 GB for the host-side one), which drove the phone into the
# memory pressure where the host's lmkd (ro.lmk.kill_heaviest_task=true) killed the guest's
# system_server and zygote. `-r`/`-n` bound the FILE, never that backlog. Evidence is still
# kept, from paths that cannot grow: gsi_switch.sh samples logcat/dmesg tails into
# persist/logcat_tail.txt + persist/dmesg_tail.txt every few seconds, the guard dumps the last
# 400 log lines when the guest's zygote disappears, and gsi_return.sh copies out whatever
# /data/gsiboot_guest_log.txt an older session left inside the image.
# [overlay: art_compile, part 1] The zygote maps the ART boot image once, when it starts, and every app's compiled code is
# only accepted by a runtime that has the same boot image. On the first start of a fresh userdata there is none yet, so the
# zygote ran without it and the compiled apps were ignored until the guest was started a second time. Build it now, before the
# zygote exists: about a minute, only when odrefresh says it is missing or stale (one second otherwise).
if ov_on art_compile && [ -x /apex/com.android.art/bin/odrefresh ] && [ -s /data/zygote_env ]; then
    (
        export ANDROID_ROOT=/system ANDROID_DATA=/data ANDROID_STORAGE=/storage ANDROID_ART_ROOT=/apex/com.android.art \
               ANDROID_I18N_ROOT=/apex/com.android.i18n ANDROID_TZDATA_ROOT=/apex/com.android.tzdata
        while IFS= read -r l; do
            case "$l" in BOOTCLASSPATH=*|DEX2OATBOOTCLASSPATH=*|SYSTEMSERVERCLASSPATH=*|STANDALONE_SYSTEMSERVER_JARS=*) export "$l" ;; esac
        done < /data/zygote_env
        # /data/misc/apexdata is normally created by system_server itself (as the system user) the first time a module needs its data
        # folder; created here as root it would stay closed to it ("Cannot write into stats data directory:
        # /data/misc/apexdata/com.android.tethering/netstats" killed system_server in a loop). Give it to the system user.
        [ -d /data/misc/apexdata ] || NEWAD=1
        mkdir -p /data/misc/apexdata/com.android.art/dalvik-cache
        [ "$NEWAD" = 1 ] && { chown 1000:1000 /data/misc/apexdata; chmod 0771 /data/misc/apexdata; }
        if /apex/com.android.art/bin/odrefresh --check > /dev/null 2>&1; then
            echo "boot image up to date"
        else
            echo "building the boot image $(date +%T)"
            timeout 900 nice -n 5 /apex/com.android.art/bin/odrefresh --compile
            echo "odrefresh rc=$? $(date +%T)"
        fi
    ) > $HOSTLOG/odrefresh_pre.log 2>&1
    echo "[inner] art_compile: $(tail -n 1 $HOSTLOG/odrefresh_pre.log 2>/dev/null)"
fi
# [overlay: art_compile, part 2] Compile the launcher, SystemUI, Settings and the dialer against that image, in the background
# and at the lowest priority, after the UI is up (see art_tune.sh). They are restarted once when new code was made.
if ov_on art_compile && [ -x /data/art_tune.sh ]; then
    ( sleep 150; /system/bin/sh /data/art_tune.sh ) </dev/null >/dev/null 2>&1 &
fi
# [overlay: guest_magisk] su for the guest through Magisk's daemon, set up before the zygote so every app sees the mounts.
if ov_on guest_magisk && [ -x /data/guest_magisk.sh ]; then
    /system/bin/sh /data/guest_magisk.sh
    echo "[inner] guest_magisk: $(tail -n 3 /data/guest_magisk.log 2>/dev/null | tr '
' ' ')"
fi
# The guest has no init to start a root service. Start GsiBoot's own daemon here, after
# every mount is in place and just before the zygote, so the guest app and any app the user
# grants can use su and return to the host. In enforcing mode this is also where SELinux
# is raised again, after the daemon has taken the kernel domain.
if [ -x /data/local/tmp/guest_rootd.sh ]; then
    /system/bin/sh /data/local/tmp/guest_rootd.sh
    tail -n 4 /data/local/tmp/gsiboot-rootd.log 2>/dev/null
else
    echo "[inner] guest_rootd.sh missing; guest root disabled"
fi
echo "[inner] env file: $(wc -l < /data/zygote_env 2>/dev/null) lines; starting zygote (supervised)"
# Supervised, not exec'd: the guest's zygote is SIGKILLed about 90 s into every session
# (zygote_exec reports "killed by signal 9"; nothing in userspace logs who did it). Without
# this, its death left system_server spinning on "Connection refused" until the phone reset.
# zygote_exec now waits for it, so this loop can simply start it again - system_server
# reconnects to the socket on its own.
rc=0
while true; do
    /data/zygote_exec
    rc=$?
    # The zygote died, so every app it forked is an orphan the guest has no init to clean up. They kept running next to the new
    # system_server (several com.miui.home copies, stale SystemUI): wasted CPU and heat, and windows owned by processes the new
    # ActivityManager does not know, which also ate touch. The guest is the only user of app_process here, so end them all.
    for pe in /proc/[0-9]*; do
        case "$(readlink $pe/exe 2>/dev/null)" in */app_process64|*/app_process32|*/app_process) kill -9 "${pe#/proc/}" 2>/dev/null ;; esac
    done
    echo "[inner] zygote_exec exited with $rc; restarting in 3s" >> /data/zygote_restart.log
    cp /data/zygote_restart.log "$HOSTLOG/zygote_restart.log" 2>/dev/null
    sleep 3
done
rc=$?
echo "[inner] zygote_exec exited with $rc"
cp /data/zygote_stderr.log $HOSTLOG/zygote_stderr.log 2>/dev/null
cp /data/derive_classpath.log $HOSTLOG/derive_classpath.log 2>/dev/null
exit $rc
