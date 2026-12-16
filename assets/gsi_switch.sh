#!/system/bin/sh
# Hand the screen over to the guest. Everything is reversible with gsi_return.sh,
# and a reboot undoes it too because no partition is written.
. /data/local/tmp/gsiboot/common.sh
log() { echo "[switch] $*"; }
rm -f "$STAGE/return_request"

# This script is started by the GsiBoot app, and stopping the host zygote kills
# that app. Android then kills the app's whole cgroup, which used to take this
# script with it right after "stopping host UI stack": the guest never launched
# and the phone sat on the boot logo. Leave the app's cgroup and session first.
if [ -z "$GSI_DETACHED" ]; then
    for c in /sys/fs/cgroup/cgroup.procs /acct/cgroup.procs /dev/cg2_bpf/cgroup.procs; do
        [ -w "$c" ] && echo $$ > "$c" 2>/dev/null && break
    done
    export GSI_DETACHED=1
    exec $BB setsid /system/bin/sh "$0" "$@" </dev/null
fi

# The app's root shell can run inside the app's own mount namespace (KernelSU hands the caller's namespace on), and every mount made
# there would be invisible to the zygote, SurfaceFlinger and everything else. Re-enter the system's namespace (pid 1's) first.
# (The app's private /data/data/com.gsiboot mounts are also why the leftover-mount check below must match our stage path only.)
if [ -z "$GSI_NS_DONE" ] && [ "$(readlink /proc/self/ns/mnt)" != "$(readlink /proc/1/ns/mnt)" ]; then
    export GSI_NS_DONE=1
    exec $BB nsenter -t 1 -m -- /system/bin/sh "$STAGE/gsi_switch.sh" "$@" </dev/null
fi

# Samsung boot-loop protection (bootchecker, started by init whenever the host zygote enters "restarting", plus Android's crash-recovery
# counter) reboots the phone ("reboot,rescueparty_by_bootchecker_r2") when the host framework keeps failing to start. The prepare step
# below masks the host framework on purpose, so every session looks like a boot loop to it, and the effect adds up over test runs
# (crashrecovery.rescue_boot_count was already 2). So the killer for bootchecker starts HERE, before anything is masked, and reacts
# several times a second; the counter is reset for the session. (The same killer also keeps running through the session.)
if true; then
    printf '#!/system/bin/sh
# gsi_bc_kill
n=0
while true; do for p in $(pidof bootchecker bootchecker-bootc); do kill -9 $p 2>/dev/null; done; if [ $n -lt 1000 ]; then n=$((n + 1)); sleep 0.3; else sleep 3; fi; done
' > "$STAGE/gsi_bc_kill.sh"
    pkill -9 -f gsi_bc_kill.sh 2>/dev/null
    chmod 755 "$STAGE/gsi_bc_kill.sh"
    $BB setsid nohup /system/bin/sh "$STAGE/gsi_bc_kill.sh" </dev/null >/dev/null 2>&1 &
    log "bootchecker killer started (before prepare)"
fi
"$RP" -n crashrecovery.rescue_boot_count 0 2>/dev/null

# [overlay: samsung_touch] Galaxy A-series touch panels (Goodix, sec_input driver) follow a display-state signal that the Samsung
# framework writes; with the host framework gone the driver keeps believing the display is OFF ("enabled_store: DISPLAY_STATE_OFF"),
# keeps the controller disabled (no coordinates, only the double-tap-to-wake key) and the guest screen is dead to touch. Writing
# "2,1" (display ON) to /sys/class/sec/tsp/enabled resumes the controller, but at boot the driver already reads 1 while the controller
# sits in its low-power (double-tap-to-wake) mode with its interrupt silent, so a plain "2,1" does nothing. A "1,0" first (full suspend,
# reads 0) followed by "2,1" runs the driver full resume (interrupt enabled, coordinates flow). Done each time the backlight comes on,
# which also covers the screen timeout; a reading of 0 while the screen is lit is answered with "2,1".
if ov_on samsung_touch && [ -e /sys/class/sec/tsp/enabled ]; then
    printf '#!/system/bin/sh
# gsi_touch
T=/sys/class/sec/tsp/enabled
B=/sys/class/backlight/panel/brightness
lit=0
while true; do
    bl=$(cat $B 2>/dev/null)
    if [ "${bl:-0}" -gt 0 ] 2>/dev/null; then
        if [ $lit = 0 ]; then
            lit=1
            printf 1,0 > $T 2>/dev/null
            sleep 0.5
            printf 2,1 > $T 2>/dev/null
        elif [ "$(cat $T 2>/dev/null)" = 0 ]; then
            printf 2,1 > $T 2>/dev/null
        fi
    else
        lit=0
    fi
    sleep 0.5
done
' > "$STAGE/gsi_touch.sh"
    chmod 755 "$STAGE/gsi_touch.sh"
    pkill -9 -f gsi_touch.sh 2>/dev/null
    $BB setsid nohup /system/bin/sh "$STAGE/gsi_touch.sh" </dev/null >/dev/null 2>&1 &
    log "samsung_touch: display-state helper started"
fi

[ -f "$SYSTEM_IMG" ] || { log "ERROR: import a system image first"; exit 1; }
[ -f "$USERDATA_IMG" ] || { log "ERROR: create the userdata image first"; exit 1; }
[ -x "$BB" ] || { log "ERROR: busybox not found; open Settings and download BusyBox"; exit 1; }
[ -f "$STAGE/zygote_exec" ] && [ -f "$STAGE/apexinfo" ] || { log "ERROR: zygote_exec/apexinfo missing (run step 1)"; exit 1; }

# Refuse to start twice.
if pidof zygote_exec >/dev/null 2>&1; then log "guest already running"; exit 1; fi

# [safety 2026-10-25] Refuse to start on top of a session that was not returned cleanly.
# This step STOPS the host framework; doing that over a half-unmounted tree (a session that
# died, or a second boot started while the first was still reverting) is what turned a normal
# boot into the Redmi Note 14 data loss: the host's PackageManagerService then reconciles
# /data/app while that path still points into the guest image. All of it is checkable, so
# check it, and stop before anything is stopped or mounted.
# Leftover mounts of an earlier session (a return that did not finish, an app killed mid-start): when no guest
# process exists they are dead weight, and the cleanup below only touches mounts of our own stage directory
# (the host's /mnt copies are made private before they are detached). Do it here instead of asking the user to
# reboot.
# Never with a host data bridge among them (an old version bind-mounted guest trees over the host's /data/app,
# /data/user ...): unmounting those while the host framework runs is what rebooted the phone. Those need a reboot.
if grep -q "$STAGE" /proc/mounts 2>/dev/null && ! pidof zygote_exec gsizygote64 >/dev/null 2>&1    && ! ps -A -o ARGS 2>/dev/null | grep -q "[g]si_inner.sh"    && ! grep -E ' /data/(data|app|app-staging|user|user_de|dalvik-cache|misc/profiles|misc_ce|misc_de) ' /proc/mounts 2>/dev/null | grep -q '^/dev/block/loop'; then
    log "clearing $(grep -c "$STAGE" /proc/mounts) mount(s) left by an earlier session (no guest is running)"
    cleanup_mounts
fi
if grep -q "$STAGE" /proc/mounts 2>/dev/null; then
    log "FATAL: mounts from an earlier attempt are still active ($(grep -c "$STAGE" /proc/mounts) entries)"
    log "       reboot the phone, then start again - nothing was changed"
    exit 1
fi
# Markers left by a session that ended with a reboot (nothing mounted above, so the earlier mount check
# already proved the guest tree is gone). If the phone has also booted since they were written and no guest
# process exists, they are dead: clear them instead of making the user do it. (session_open stays: prepare
# uses it to repair the host package database.) A marker younger than this boot means a live or just-ended
# session and is still refused below.
if [ -e "$STAGE/guest_up" ] || [ -s "$STAGE/takeover.pid" ]; then
    BOOT_EPOCH=$(( $(date +%s) - $(cut -d. -f1 /proc/uptime) ))
    MARK_EPOCH=$(stat -c %Y "$STAGE/guest_up" "$STAGE/takeover.pid" 2>/dev/null | sort -n | tail -n 1)
    if [ -n "$MARK_EPOCH" ] && [ "$MARK_EPOCH" -lt "$BOOT_EPOCH" ] && ! pidof zygote_exec gsizygote64 >/dev/null 2>&1        && ! ps -A -o ARGS 2>/dev/null | grep -q "[g]si_inner.sh"; then
        log "clearing markers from a session that ended with a reboot ($(ls $STAGE/guest_up $STAGE/takeover.pid 2>/dev/null | tr '
' ' '))"
        rm -f "$STAGE/guest_up" "$STAGE/takeover.pid" "$STAGE/session_live" "$STAGE/deadman.pid" "$STAGE/session.sid" "$STAGE/svckeep.pid" "$STAGE/guard.log"
    fi
fi
if [ -e "$STAGE/guest_up" ] || [ -s "$STAGE/takeover.pid" ]; then
    log "FATAL: a previous session left its state behind ($(ls $STAGE/guest_up $STAGE/takeover.pid 2>/dev/null | tr '\n' ' '))"
    log "       reboot the phone, then start again - nothing was changed"
    exit 1
fi
# The prepare step runs /system/bin tools; when the host /system is not the host's (a stale
# image mount over it), they fail with "No such file or directory" and the boot turns into a
# half-migrated state. Verify a few before stopping the host UI.
rm -f "$STAGE"/takeover.log "$STAGE"/sf.log "$STAGE"/zygote_stderr.log "$STAGE"/derive_classpath.log "$STAGE"/guard.log "$STAGE"/guest_up "$STAGE"/framework_guard.log

# The phone sometimes hard-reboots after a session (ro.boot.bootreason=kernel_panic). The
# panic trace of the PREVIOUS boot sits in pstore, and reading it needs root - which only
# exists at the start of a session like this one. Save it before anything else runs, so a
# panic can be read afterwards without another root window.
if [ -d /sys/fs/pstore ]; then
    for f in /sys/fs/pstore/console-ramoops-0 /sys/fs/pstore/console-ramoops /sys/fs/pstore/dmesg-ramoops-0; do
        [ -f "$f" ] || continue
        if cp -f "$f" "$STAGE/panic_prev.txt" 2>/dev/null; then
            log "saved the previous boot's pstore ($(wc -c < "$STAGE/panic_prev.txt" 2>/dev/null) bytes)"
            break
        fi
    done
fi

for t in rm grep tr basename sed sh; do
    [ -x "/system/bin/$t" ] || { log "FATAL: /system/bin/$t is missing or not executable; reboot the phone"; exit 1; }
done
# One real invocation each: a stale image mount makes these fail with ENOENT even though the
# entry exists (the linker they were built against is not there any more).
printf 'probe\n' > "$STAGE/.probe" 2>/dev/null && /system/bin/grep -q probe "$STAGE/.probe" 2>/dev/null || \
    { log "FATAL: /system/bin tools cannot run (host /system is not the host's); reboot the phone"; exit 1; }
/system/bin/rm -f "$STAGE/.probe" 2>/dev/null
[ "$(pidof zygote64 system_server | wc -w)" -ge 1 ] || log "WARNING: the host framework is already down; the return may be needed first"

# A leftover apexfake from a previous session (bound over dmabuf_dump) still holds
# the apexservice name in servicemanager. When it finally dies, its late death
# notification removes the CURRENT session's registration too and the guest's
# system_server sees no apexservice. Clear any strays before launching.
STRAYS="$(pidof dmabuf_dump apexfake 2>/dev/null)"
[ -n "$STRAYS" ] && { log "killing leftover apexfake: $STRAYS"; kill -9 $STRAYS 2>/dev/null; }

# Remember the host's mode so gsi_return.sh restores exactly that, not a guess.
# Keep a mode recorded by a session that was never returned from: it is the real one.
[ -s "$STAGE/selinux_prev" ] || getenforce > "$STAGE/selinux_prev" 2>/dev/null
if [ "$SELINUX_PERMISSIVE" = 1 ]; then
    setenforce 0 2>/dev/null
    log "SELinux set to permissive (was $(cat $STAGE/selinux_prev))"
else
    # Enforcing is the *final* state, asked for by the host option. Prepare and mount in
    # permissive so the guest can start at all; guest_rootd.sh gives rootd u:r:kernel:s0 and
    # only then raises SELinux again.
    setenforce 0 2>/dev/null
    log "SELinux permissive while preparing; the guest enforces it after rootd starts (was $(cat $STAGE/selinux_prev))"
fi
[ "$(getenforce 2>/dev/null)" = Permissive ] || log "WARNING: setenforce 0 was refused"

set_prop ro.control_privapp_permissions log
set_prop persist.sys.disable_rescue true
set_prop sys.rescue_boot_count 0
set_prop audio.offload.disable 1
set_prop audio.deep_buffer.media false

# Report a loss recorded by gsi_return.sh's host_data_check before we touch anything.
# (The bridges themselves are hard-checked in gsi_prepare.sh now.)
for f in "$STAGE"/HOST_DATA_LOST_*; do
    [ -f "$f" ] || continue
    log "WARNING: the previous session lost host app data: $(basename "$f" | sed 's/HOST_DATA_LOST_//') ($(wc -l < "$f") entries): $(head -3 "$f" | tr '\n' ' ')"
done

log "mounting"
if ! /system/bin/sh "$STAGE/gsi_prepare.sh"; then
    [ "$(cat "$STAGE/selinux_prev" 2>/dev/null)" = Enforcing ] && setenforce 1 2>/dev/null
    rm -f "$STAGE/selinux_prev"
    # prepare masks the host framework before it can fail later on: give the phone back instead of leaving the
    # host UI dead behind the sleeping stand-in.
    record_boot_result failed prepare_failed "gsi_prepare.sh failed before the guest launched"
    if grep -q ' /system/bin/app_process64 ' /proc/mounts 2>/dev/null; then
        log "ERROR: prepare failed after the host framework was masked: returning the phone"
        $BB nohup /system/bin/sh "$STAGE/gsi_return.sh" </dev/null >"$STAGE/return_after_failed_prepare.log" 2>&1 &
    else
        log "ERROR: prepare failed, host untouched (SELinux: $(getenforce 2>/dev/null))"
    fi
    exit 1
fi

# adbd is the way back in; keep it alive while the guest rewrites the USB config.
if ! ps -ef 2>/dev/null | grep -v grep | grep -q gsi_adb_watch; then
    cat > $STAGE/gsi_adb_watch.sh <<'ADBW'
#!/system/bin/sh
while true; do
    sleep 10
    [ "$(getprop init.svc.adbd)" = running ] || setprop ctl.start adbd
    case "$(getprop sys.usb.config)" in *adb*) ;; *) setprop sys.usb.config "$(getprop sys.usb.config),adb" ;; esac
done
ADBW
    chmod 755 $STAGE/gsi_adb_watch.sh
    $BB nohup /system/bin/sh $STAGE/gsi_adb_watch.sh </dev/null >/dev/null 2>&1 &
fi

# The guest shares the host's property area, so it would believe it runs on the
# host's Android version. Mainline modules then pick code paths for APIs the
# guest's own libbinder_ndk lacks (libstatspull calls
# AIBinder_Class_setTransactionCodeToFunctionNameMap through a null pointer when
# the guest is an older Android than the property says). Present the guest's
# version for the duration of the session; gsi_return.sh restores the originals.
log "mirroring the guest's Android version properties"
[ -x "$RP" ] || log "WARNING: resetprop not found at $RP; the guest will see the host's Android version"
# Start from the host's real values even if an earlier session was never returned.
restore_host_props
: > "$STAGE/props_prev"
for f in "$ROOTFS/system/build.prop" "$ROOTFS/product/etc/build.prop" "$ROOTFS/system_ext/etc/build.prop"; do
    [ -f "$f" ] || continue
    # The product and system_ext trees can be the HOST's (Samsung hosts keep theirs) and their build.prop carries the host's
    # unprefixed ro.build.version.* too. Only the system image says which Android the guest framework is: taking the
    # host's sdk 37 for a Lineage (Android 16) guest made ART abort the zygote ("Can't overwrite value of ... EGL_NO_CONTEXT").
    case "$f" in */system/build.prop) skip='^$' ;; *) skip='^ro[.]build[.]version[.]' ;; esac
    grep -E '^ro\.([a-z_]+\.)?build\.version\.(sdk|release|release_or_codename|release_or_preview_display|codename|preview_sdk)=' "$f" | grep -vE "$skip" | \
    while IFS== read -r k v; do
        echo "$k=$(getprop $k)" >> "$STAGE/props_prev"
        "$RP" -n "$k" "$v" 2>/dev/null && log "  $k=$v"
    done
done
if [ -n "$(getprop ro.build.version.sdk_full)" ]; then
    echo "ro.build.version.sdk_full=$(getprop ro.build.version.sdk_full)" >> "$STAGE/props_prev"
    "$RP" -n ro.build.version.sdk_full "$(getprop ro.build.version.sdk).0" 2>/dev/null
fi
log "sdk is now $(getprop ro.build.version.sdk)"
# The guest's PackageManagerService refuses to start ("PMS compiler filter settings are bad") unless every pm.dexopt.<reason> it knows
# has a value. The properties come from the build that ships the framework; the host's own (Android 17 One UI) set lacks the reasons
# Android 15 added (baseline, first-use, install-create-dm, secondary). Give those AOSP's defaults for the session only when empty;
# gsi_return.sh deletes them again through props_prev.
for kv in baseline=speed-profile first-use=speed-profile install-create-dm=speed-profile secondary=speed-profile; do
    k="pm.dexopt.${kv%%=*}"
    [ -z "$(getprop $k)" ] || continue
    echo "$k=" >> "$STAGE/props_prev"
    "$RP" -n "$k" "${kv#*=}" 2>/dev/null && log "  $k=${kv#*=} (host had none)"
done
# A 64+32 bit host (Galaxy A35: ro.zygote=zygote64_32, abilist32=armeabi-v7a) makes the guest's system_server expect a
# secondary 32-bit zygote: at boot-complete it connects to the "zygote_secondary" socket, fails, and dies with "Failed to
# inform zygote of boot_completed". Only the 64-bit zygote is started for the guest, so say so (32-bit-only apps will not run).
rm -f "$STAGE/abi_prev"
if [ -n "$(getprop ro.product.cpu.abilist32)" ]; then
    for k in ro.zygote ro.product.cpu.abilist ro.product.cpu.abilist32 ro.product.cpu.abilist64; do
        echo "$k=$(getprop $k)" >> "$STAGE/abi_prev"
    done
    "$RP" -n ro.zygote zygote64 2>/dev/null
    "$RP" -n ro.product.cpu.abilist arm64-v8a 2>/dev/null
    "$RP" -n ro.product.cpu.abilist32 "" 2>/dev/null
    "$RP" -n ro.product.cpu.abilist64 arm64-v8a 2>/dev/null
    log "guest runs a 64-bit zygote only: ro.zygote=$(getprop ro.zygote) abilist=$(getprop ro.product.cpu.abilist) (host values kept in abi_prev)"
fi
# The wall clock is shared with the host, and an image booting without a network time source can
# move it (a ColorOS session left the phone months off). Remember it; gsi_return.sh puts it back.
echo "$(date +%s) $(cut -d. -f1 /proc/uptime)" > "$STAGE/clock_prev"

# The host uses file-based encryption, but the guest's /data is a plain image and the
# guest's init never sets up FBE, so its vold has no CE keys or encryption options.
# With ro.crypto.type=file, LockSettingsService's first-boot setCeStorageProtection
# then fails in vold ("EncryptionOptions not initialized") and the exception kills the
# guest system_server about 12 s in. Present the guest as unencrypted for the session.
# [overlay: crypto_none]
if ov_on crypto_none; then
    echo "ro.crypto.type=$(getprop ro.crypto.type)" >> "$STAGE/props_prev"
    "$RP" -n ro.crypto.type none 2>/dev/null && log "  ro.crypto.type=none (guest /data is not FBE)"
fi

# CompOS compiles in a protected VM through the host's hypervisor, which a guest
# cannot use. With the host's ro.config.isolated_compilation_enabled=true the guest's
# system_server starts IsolatedCompilationService, whose jar (shipped in
# com.android.virt, which also carries a boot classpath jar and so must stay mounted)
# does not match this image's framework: NoSuchMethodError on
# IPackageManagerNative.getStagedApexInfos kills system_server at boot phase 1000.
# [overlay: compos_off]
if ov_on compos_off; then
    echo "ro.config.isolated_compilation_enabled=$(getprop ro.config.isolated_compilation_enabled)" >> "$STAGE/props_prev"
    "$RP" -n ro.config.isolated_compilation_enabled false 2>/dev/null && log "  ro.config.isolated_compilation_enabled=false (no CompOS in the guest)"
fi

# The host reports drm.service.enabled=true but runs no drmserver, so the guest's
# DrmManagerClientImpl gets a null service and Samsung's DrmEventService segfaults
# system_server right after BOOT_COMPLETED (saveSRL). With the property false the
# client uses its built-in no-op implementation.
# [overlay: drm]
if ov_on drm; then
    echo "drm.service.enabled=$(getprop drm.service.enabled)" >> "$STAGE/props_prev"
    "$RP" -n drm.service.enabled false 2>/dev/null && log "  drm.service.enabled=false (no drmserver on the host)"
fi

# [overlay: vold_checkpoint] Priming vold (gsi_inner.sh) did not stop the end-of-boot commit from failing on a Redmi 14C (system_server
# reboots the guest with "Checkpoint commit failed", which can never happen here). AOSP's vold skips the commit and reports success when
# persist.vold.dont_commit_checkpoint is 1. Session only: gsi_return.sh puts the host's value back through props_prev.
if ov_on vold_checkpoint; then
    echo "persist.vold.dont_commit_checkpoint=$(getprop persist.vold.dont_commit_checkpoint)" >> "$STAGE/props_prev"
    "$RP" -n persist.vold.dont_commit_checkpoint 1 2>/dev/null && log "  persist.vold.dont_commit_checkpoint=1 (skip the checkpoint commit)"
fi

# The host's persistent data block (factory-reset protection) must never be reachable from the
# guest: with ro.frp.pst set, the guest's PersistentDataBlockService turns FRP on from the host's
# Google account and then throws "FRP is active" the moment LockSettings creates a synthetic
# password, which kills system_server and leaves the launcher stuck. Without the property the
# service is not started, and the real FRP partition cannot be written.
echo "ro.frp.pst=$(getprop ro.frp.pst)" >> "$STAGE/props_prev"
"$RP" -n ro.frp.pst "" 2>/dev/null && log "  ro.frp.pst cleared (guest has no persistent data block)"

# [overlay: build_consistent] Build.isBuildConsistent() runs a VINTF check of the image against this
# phone's hardware interfaces. A newer image (ColorOS 17 on HyperOS 3) fails it, and the system then
# puts up a modal "System Android: internal problem, contact the manufacturer" dialog that sits over
# everything and cannot be dismissed. The check is skipped for eng builds, so present the session as
# one (the host's value is restored on return). Only for the images that need it: on an eng build the
# system also treats every Log.wtf as fatal for the app, and a HyperOS Settings that finds no fingerprint
# service was killed 0.3 s after each start. The HyperOS bundle therefore runs as userdebug (no dialog
# appeared there) - see the hyperos_fix overlay.
if ov_on build_consistent; then
    BT=eng
    ov_on hyperos_fix && BT=userdebug
    ov_on build_userdebug && BT=userdebug
    echo "ro.build.type=$(getprop ro.build.type)" >> "$STAGE/props_prev"
    "$RP" -n ro.build.type $BT 2>/dev/null && log "  ro.build.type=$BT (skips the VINTF consistency dialog)"
fi

# [overlay: oneui_props] Same reason as coloros_props below: Settings > Software information reads
# the One UI version from ro.build.version.oneui/sep/sem, which only init would publish from the
# image's build.prop. Without them it shows a stale "One UI 7". Publish the image's own values.
if ov_on oneui_props; then
    for k in ro.build.version.oneui ro.build.version.sep ro.build.version.sem; do
        v=$(sed -n "s/^$k=//p" "$ROOTFS/system/build.prop" 2>/dev/null | head -n 1)
        [ -n "$v" ] || continue
        echo "$k=$(getprop $k)" >> "$STAGE/props_prev"
        "$RP" -n "$k" "$v" 2>/dev/null && log "  $k=$v"
    done
fi

# [overlay: coloros_props] The guest never runs init, so the image's build.prop is only read by
# our own scripts: ColorOS asks the shared property service for its identity and feature
# properties and gets the host's HyperOS values or nothing. Two visible results: Settings >
# About device dies with java.lang.NumberFormatException while parsing the OS version, and the
# animation level is unset, so ColorOS runs its cheapest transitions. Publish the image's own
# OS version properties and turn on the flagship animation level.
if ov_on coloros_props; then
    PROPS="$ROOTFS/system/build.prop $ROOTFS/my_product/build.prop $ROOTFS/system_ext/build.prop"
    for k in ro.build.version.oplusrom ro.build.version.oplusrom.display ro.vendor.oplus.version \
             ro.build.version.incremental; do
        v=""
        for f in $PROPS; do
            [ -f "$f" ] || continue
            v=$(sed -n "s/^$k=//p" "$f" 2>/dev/null | head -n 1)
            [ -n "$v" ] && break
        done
        [ -n "$v" ] || continue
        echo "$k=$(getprop $k)" >> "$STAGE/props_prev"
        "$RP" -n "$k" "$v" 2>/dev/null && log "  $k=$v"
    done
    # Animation level: 1 is what the image's own build.prop ships (its lowest), 2 is the
    # high-end level ColorOS uses on flagship builds. upgrade_anim_level turns on the newer
    # (parallel) transition set that ships with it.
    echo "persist.sys.oplus.anim_level=$(getprop persist.sys.oplus.anim_level)" >> "$STAGE/props_prev"
    "$RP" -n persist.sys.oplus.anim_level 2 2>/dev/null && log "  persist.sys.oplus.anim_level=2 (high-end animations)"
    echo "persist.sys.oplus.upgrade_anim_level=$(getprop persist.sys.oplus.upgrade_anim_level)" >> "$STAGE/props_prev"
    "$RP" -n persist.sys.oplus.upgrade_anim_level 1 2>/dev/null && log "  persist.sys.oplus.upgrade_anim_level=1 (parallel transitions)"
fi

# Control measurement: what does the host servicemanager tell THIS root context
# before anything is stopped? (If it is already 0, the guest is not the problem.)
log "host-side servicemanager as root: $(service list 2>&1 | head -n 1)"

# Hardware watchdog. On this phone a host system process keeps /dev/watchdog fed; once
# the host UI stack is stopped nobody does, and every session longer than about a
# minute ended in a PMIC hard reset (PonReason.HARD_RESET, logged as a kernel panic).
# OneLineage feeds it for the same reason on the same hardware. Like OneLineage, the
# feeder keeps running until the next reboot: stopping it after it has armed the
# device would itself trigger a reset.
# Samsung Exynos phones (Galaxy A35) add a kernel "softdog" on /dev/watchdog1 that panics the phone 100 s after the last
# ping; the host's system_server pings it. wdfeed opens the node once, keeps the descriptor across the pivot_root and
# pings it for the rest of the session. The shell loop below reopens the node by path every round, which cannot work
# once the root has switched, so it is only the fallback when the binary is missing.
if [ -x "$STAGE/wdfeed" ] && ! ps -A 2>/dev/null | grep -q wdfeed; then
    $BB setsid nohup "$STAGE/wdfeed" /dev/watchdog1 2 </dev/null >"$STAGE/wdfeed.log" 2>&1 &
    sleep 1
    log "watchdog feeder (wdfeed) started: $(head -c 200 "$STAGE/wdfeed.log" 2>/dev/null | tr '\n' ' ')"
elif ! ps -A 2>/dev/null | grep -q gsi_wdog_feed; then
    printf '#!/system/bin/sh\n# gsi_wdog_feed\nwhile true; do echo -n 1 > /dev/watchdog 2>/dev/null; sleep 2; done\n' > "$STAGE/gsi_wdog_feed.sh"
    chmod 755 "$STAGE/gsi_wdog_feed.sh"
    $BB nohup /system/bin/sh "$STAGE/gsi_wdog_feed.sh" </dev/null >/dev/null 2>&1 &
    log "watchdog feeder started"
fi

# The bootchecker killer is started at the top of this script (before the prepare step) and keeps running through the session.

# [overlay: block_guard] Root inside the guest (Magisk's "Install" button, any root app, a stray dd) can write the phone's boot
# partitions through the block devices the guest sees. Magisk or not, a bad write there bricks the phone. For the session the
# kernel is told those devices are read-only (BLKROSET): writes fail with EPERM even for root, and nothing is flashed or changed
# permanently. Only unmounted, boot-critical devices are listed; /data, /metadata, /efs and /cache stay writable. gsi_return.sh
# undoes it, and a reboot clears it anyway.
if ov_on block_guard; then
    : > "$STAGE/block_guard.list"
    for n in boot init_boot vendor_boot recovery dtbo vbmeta vbmeta_system vbmeta_vendor super uh; do
        d=/dev/block/by-name/$n
        [ -e "$d" ] || continue
        r=$(readlink -f "$d")
        grep -q "^$r " /proc/mounts && continue
        [ "$($BB blockdev --getro "$d" 2>/dev/null)" = 0 ] || continue
        $BB blockdev --setro "$d" 2>/dev/null && echo "$r" >> "$STAGE/block_guard.list"
    done
    log "block_guard: write-protected $(wc -l < "$STAGE/block_guard.list") devices: $(tr '\n' ' ' < "$STAGE/block_guard.list")"
fi

# A warm reset wipes logd and leaves pstore readable only by root, which a reset usually
# takes away - so the evidence of what killed a session was gone every time. Keep a copy of
# the kernel log and of every logcat buffer in a plain direcotry on /data: files survive the
# reset, and after the next boot they say who reset the phone and what the guest said last.
# Rewritten on every launch, like the AEE block: a cached copy from an earlier build kept
# writing 275 MB of logcat to the flash long after the version that caused it was replaced.
if true; then
    cat > "$STAGE/persist_logs.sh" <<'PEOF'
#!/system/bin/sh
# gsiboot: recorder for a session that may end in a reset instead of a return
ST=/data/local/tmp/gsiboot/persist
TMP=/dev
OUT=/data/local/tmp/gsiboot/persist
mkdir -p "$ST"
# A reset takes root away, so the files have to be readable by the plain adb shell user, or
# the evidence is locked inside them exactly when it is needed.
umask 022
# Scratch space in tmpfs, /data gets only small tails. The first version of this recorder
# wrote its buffers straight to /data and produced 461 MB in minutes - on the same f2fs
# that hosts the guest's disk image, which is exactly the kind of I/O that parks threads in
# D state (and MTK's hang_detect then warm-resets the phone).
( while true; do
    # The charger driver logs an empty [smartcharging] line thousands of times a second on
    # this phone, which filled the whole tail with nothing useful - the hang/panic lines that
    # matter were pushed out of it. Drop the firehose, keep everything else.
    dmesg 2>/dev/null | grep -av 'smartcharging' > "$TMP/gsi_dmesg.txt"
    tail -c 120000 "$TMP/gsi_dmesg.txt" > "$OUT/dmesg_tail.txt" 2>/dev/null
    chmod 644 "$OUT/dmesg_tail.txt" 2>/dev/null
    # The trace ring buffer is slow to read (a second of one core per read): once a minute is enough.
    n=$((n + 1))
    [ $((n % 10)) = 1 ] && [ -r /sys/kernel/tracing/trace ] && tail -c 60000 /sys/kernel/tracing/trace > "$OUT/trace_tail.txt" 2>/dev/null
    # Every 6 s, not every second: dumping the whole kernel log and the trace ring buffer cost a
    # full CPU core for the whole session once the guest was up (load average 24 on 8 cores).
    sleep 6
done ) &
# logcat is SAMPLED, never streamed. `logcat -f` keeps its backlog in RAM when the writer
# cannot keep up, and a crash-looping guest made it grow to 4.6 GB - which put the whole
# phone under memory pressure and made the host's lmkd SIGKILL the guest's system_server
# and zygote about 90 s into every session. A dump of the last lines every few seconds is
# all that is needed to see what happened right before a reset, and costs nothing.
( while true; do
    sleep 15
    logcat -d -b all -v threadtime -t 600 2>/dev/null > "$OUT/logcat_tail.txt"
    # The storage checkpoint, kept on its own: a failed end-of-boot commit reboots the guest ("Checkpoint commit
    # failed") and the tail above is full of the shutdown by the time anyone reads it. The priming call is
    # repeated every 2 s by gsi_inner.sh, so its own line is dropped.
    logcat -d -b all -v threadtime -s Checkpoint:V vold:V VoldNativeService:V StorageManagerService:V 2>/dev/null \
        | grep -av "needsCheckpoint called" | tail -n 150 > "$OUT/checkpoint_log.txt"
    chmod 644 "$OUT/logcat_tail.txt" "$OUT/checkpoint_log.txt" 2>/dev/null
done ) &
wait
PEOF
    chmod 755 "$STAGE/persist_logs.sh"
fi
rm -rf "$STAGE/persist"; mkdir -p "$STAGE/persist"
$BB nohup /system/bin/sh "$STAGE/persist_logs.sh" </dev/null >/dev/null 2>&1 &
log "reset recorder started (persist/dmesg_tail.txt, persist/logcat_tail.txt)"
# Name the writer of /proc/sysrq-trigger. `c` there is an unconditional kernel panic, so the
# process that does it is what turns a guest crash into a lost session and a lost root; a
# kprobe records its comm and pid in the trace buffer, which the recorder copies to /data
# once a second. write_sysrq_trigger is the sysfs/procfs handler; __handle_sysrq is used
# instead on kernels where that symbol is not probeable.
if [ -d /sys/kernel/tracing ]; then
    T=/sys/kernel/tracing
    for sym in write_sysrq_trigger __handle_sysrq; do
        echo 'p:gsisysrq '$sym > "$T/kprobe_events" 2>/dev/null || continue
        if echo 1 > "$T/events/kprobes/gsisysrq/enable" 2>/dev/null; then
            echo stacktrace > "$T/events/kprobes/gsisysrq/trigger" 2>/dev/null
            echo 1 > "$T/tracing_on" 2>/dev/null
            log "sysrq probe armed on $sym (persist/trace.txt)"
            break
        fi
    done
fi

# If the host was connected to Wi-Fi, host netd still has wlan0 in the host's network (for
# example netId 102). The guest then fails to put wlan0 in its own network 100 ("interface
# wlan0 assigned to netId 102, not 100"), its DNS config never reaches netd, and apps
# time out although ping works. Free the interface in every host network. Done while the
# host stack is still up and with a timeout: ndc blocks forever once it is stopped, which
# killed this script right here and left the phone on the boot logo.
if ov_on wifi_oemnetd; then
    # Destroying a network also frees its interfaces. The guest numbers its own networks from
    # 100 as well, and "Error creating network: File exists" left its mobile data unused.
    for n in $(seq 100 130); do
        $BB timeout -k 1 3 ndc network destroy $n >/dev/null 2>&1
    done
fi
log "stopping host UI stack"
setprop ctl.stop zygote
setprop ctl.stop surfaceflinger
kill -9 $(pidof bootanimation) $(pidof surfaceflinger) $(pidof system_server) \
        $(pidof zygote64) $(pidof app_process64) 2>/dev/null
# The host's media.codec speaks a different AIDL than a GSI expects and makes the
# guest spin on codec lookups; keep the rest of the media stack up.
# [overlay: own_mediaserver] A guest older than the host cannot use the host's mediaserver: on an Android 16 guest the
# host's media.player answers getCodecList with another object, and every MediaCodecList user (SoundPool decoders, the media
# provider, SystemUI) spins and floods the log. The guest then runs its own mediaserver, as it does for audio and camera.
if ov_on own_mediaserver; then
    GUARD_MEDIA=1
else
    setprop ctl.start media 2>/dev/null
fi
# The host audioserver too: the guest's Android 15 audio clients cannot parse its
# Android 17 replies (listAudioPorts fails with -22, so the media router has no
# routes and SystemUI throws "Null or empty currentSystemRoutes" in a crash loop).
# The guest starts its own audioserver against the vendor audio HAL; gsi_return.sh
# starts the host's again.
# The same for the camera: the guest's camera framework cannot talk to the host's
# Android 17 cameraserver (CameraManager.getCameraCharacteristics failed in SystemUI and
# every camera app), so the guest runs its own against the vendor camera HAL.
# [overlays: audio, camera] The host audioserver / cameraserver are only stopped when the
# matching overlay gives the guest its own.
STOP_SVCS="media.codec media.metrics wificond"
GUARD_AUDIO=0; GUARD_CAMERA=0
ov_on own_mediaserver && STOP_SVCS="$STOP_SVCS media"
ov_on audio  && { STOP_SVCS="$STOP_SVCS audioserver";  GUARD_AUDIO=1; }
ov_on camera && { STOP_SVCS="$STOP_SVCS cameraserver"; GUARD_CAMERA=1; }
rm -f "$STAGE/audio_host_fallback"
# Deterministic check, before anything is stopped: /system/etc/init/audioserver.rc stops the
# vendor audio HALs in its "init.svc.audioserver=stopped" handler, and the MTK HAL rc answers
# that with "onrestart restart audioserver". Where both clauses exist the host audio stack can
# never be held down - it bounces once a second, every bounce restarts the vendor HAL, and
# the GUEST's audioserver (bound to that HAL) dies with it, leaving the guest's AudioService
# blocking its own main thread on "IAudioPolicyService retrieved: 0x0". Leave the host stack
# alone there and let the guest use it: some audio calls fail on the version gap, but nothing
# churns and the boot proceeds.
audio_churn_pair() {  # 0 when audioserver.rc restarts the HAL and the HAL rc restarts audioserver
    grep -qs "restart vendor.audio-hal" /system/etc/init/audioserver.rc 2>/dev/null || return 1
    for f in /vendor/etc/init/*audio*.rc /vendor/etc/init/hw/*audio*.rc /odm/etc/init/*audio*.rc; do
        [ -f "$f" ] || continue
        grep -qs "restart audioserver" "$f" && return 0
    done
    return 1
}
AUDIO_MASKED=0
if [ $GUARD_AUDIO = 1 ] && audio_churn_pair; then
    # Never `stop` it (that fires the rc cascade). Instead hide the binary behind the sleeping
    # stand-in used for the host framework: init then sees a service that is "running", so no
    # stopped event, no HAL bounce, and the host's Android 16 audioserver no longer competes with
    # the guest's for the media.audio_* names (the guest's system_server was talking to it and
    # every transaction mismatched: sound, volume and routes all broken).
    if [ -x "$STAGE/mask/app_process" ] && [ -e /system/bin/audioserver ]; then
        grep -q " /system/bin/audioserver " /proc/mounts || $BB mount --bind "$STAGE/mask/app_process" /system/bin/audioserver 2>/dev/null
        grep -q " /system/bin/audioserver " /proc/mounts && AUDIO_MASKED=1
    fi
    if [ $AUDIO_MASKED = 1 ]; then
        echo "[switch] host audioserver masked (stand-in sleeps); its HAL stays up for the guest's audioserver"
    else
        echo "[switch] host audioserver and its HAL restart each other in rc and could not be masked: leaving the host audio stack running"
        touch "$STAGE/audio_host_fallback"
    fi
    GUARD_AUDIO=0
    STOP_SVCS=$(echo $STOP_SVCS | sed 's/ audioserver//')
fi
# Kill a daemon by NAME, but only the host's copies. Once the guest is up, pidof also
# returns the guest's audioserver / cameraserver / wificond (same names, different
# namespace), and a plain `kill -9 $(pidof audioserver)` from here killed the guest's
# audio daemon: it restarted, got killed again, and system_server - blocked on
# IAudioPolicyService - ended the session. The guest has no config.env in its /data.
host_kill() {
    for p in $(pidof $1 2>/dev/null); do
        [ -e "/proc/$p/root/data/local/tmp/gsiboot/config.env" ] || continue
        kill -9 $p 2>/dev/null
    done
}
for s in $STOP_SVCS; do setprop ctl.stop $s 2>/dev/null; done
host_kill media.codec; host_kill media.metrics; host_kill wificond
[ "${GUARD_MEDIA:-0}" = 1 ] && host_kill mediaserver
[ $GUARD_AUDIO = 1 ]  && host_kill audioserver
[ $GUARD_CAMERA = 1 ] && host_kill cameraserver
# the real host audioserver runs from before the mask: end it once, init relaunches the stand-in
[ $AUDIO_MASKED = 1 ] && host_kill audioserver
sleep 1
# Keep init from resurrecting the host zygote, audioserver and cameraserver while the guest runs. The
# audioserver comes back on its own: killing it restarts the vendor audio HAL, whose
# onrestart restarts audioserver, which would take the guest audioserver's names.
if [ $GUARD_AUDIO = 1 ]; then
    bounces=0
    for i in 1 2 3 4 5 6; do
        sleep 1
        if [ "$(getprop init.svc.audioserver)" = running ]; then
            bounces=$((bounces + 1))
            setprop ctl.stop audioserver
            host_kill audioserver
        fi
    done
    # audioserver.rc and the MTK audio HAL rc restart each other: `stop audioserver` fires
    #   on property:init.svc.audioserver=stopped -> stop vendor.audio-hal* -> their
    #   onrestart -> restart audioserver
    # so on this device the host audio stack can never be held down; it bounces once a
    # second instead. Every bounce kills the GUEST's audioserver (it is bound to that
    # vendor HAL, which is why it exits by design when the HAL restarts), and its clients
    # in the guest's system_server go with it - that is what ended every boot so far.
    # Detect the bounce and give up on holding it down: the guest then uses the host's
    # audio stack, which is version-mismatched (some audio calls fail), but nothing churns.
    if [ "$bounces" -ge 2 ]; then
        echo "[switch] host audioserver bounces back ($bounces/6): audio falls back to the host stack"
        echo "-- init.svc.audioserver=$(getprop init.svc.audioserver) audioserver.rc restarts its HALs on stop (MTK)" >> "$STAGE/audio_churn.log"
        touch "$STAGE/audio_host_fallback"
        GUARD_AUDIO=0
    else
        echo "[switch] host audioserver held down"
    fi
fi
# It also records what it did and the service states once a second: a guest zygote that is
# SIGKILLed mid-boot has to be traceable to whatever from the host is killing processes.
$BB nohup $BB sh -c 'while true; do
    z="$(getprop init.svc.zygote)"; a="$(getprop init.svc.audioserver)"; c="$(getprop init.svc.cameraserver)"
    # AEE is parked once before the launch, but init starts it again (it has onrestart
    # handlers), and a restarted AEE turns the guest dropping a native process into a WARM
    # RESET of the phone: boot reason kernel_panic,sysrq_trigwarmd_crash, temp root gone.
    # Keep it down for as long as the session lasts, not just at the start.
    for s in $(getprop | grep -E "aee.*running" | sed -e "s/^\[init\.svc\.//" -e "s/\].*//"); do
        setprop ctl.stop $s
        echo "$(date +%T) stopped $s" >> '"$STAGE"'/aee_guard.log
    done
    # A restart that happened before the binary mask went up runs the REAL collector, so a
    # service that is "running" has to be ended by pid as well - ctl.stop alone leaves it.
    for ap in $(ps -A -o PID,NAME 2>/dev/null | awk '{print $1" "$2}' | grep -i aee | cut -d' ' -f1); do
        kill -9 $ap 2>/dev/null && echo "$(date +%T) killed aee pid $ap" >> '"$STAGE"'/aee_guard.log
    done
    if [ "$z" = running ]; then setprop ctl.stop zygote; echo "$(date +%T) ctl.stop zygote (svc was running)" >> '"$STAGE"'/framework_guard.log; fi
    if [ '"$GUARD_AUDIO"' = 1 ] && [ ! -f '"$STAGE"'/audio_host_fallback ] && [ "$a" = running ]; then setprop ctl.stop audioserver; fi
    if [ '"$GUARD_CAMERA"' = 1 ] && [ "$c" = running ]; then setprop ctl.stop cameraserver; fi
    echo "$(date +%T) zygote_svc=$z zygote64=$(pidof zygote64) ss=$(pidof system_server) aud=$(pidof audioserver)" >> '"$STAGE"'/framework_guard.log
    sleep 1
done' </dev/null >/dev/null 2>&1 &
echo $! > $STAGE/zygote_guard.pid

# A hard reset (holding power) loses whatever f2fs has not flushed, which left zero-filled
# logs and no way to tell how far the guest got. That was why this exists - but a `sync` of
# the whole filesystem every 5 s also forces writeback of the guest's 64 GB disk image while
# the guest is booting in it, and a thread stuck in that writeback is in uninterruptible
# sleep (D state). MTK's kernel-side hang_detect watches for exactly that and answers with a
# sysrq warm reset, taking the session and the temporary root with it. The resets here are
# warm resets (RAM survives), so the flush buys nothing: keep it for the small log files
# only and make it rare.
pkill -f gsi_syncer.sh 2>/dev/null
printf '#!/system/bin/sh\nwhile true; do sync /data/local/tmp/gsiboot 2>/dev/null || sync; sleep 30; done\n' > "$STAGE/gsi_syncer.sh"
chmod 755 "$STAGE/gsi_syncer.sh"
$BB nohup /system/bin/sh "$STAGE/gsi_syncer.sh" </dev/null >/dev/null 2>&1 &
echo $! > "$STAGE/syncer.pid"

# The guest starts its own vold; remember the host's so gsi_return.sh can tell them apart.
for p in $(pidof vold 2>/dev/null); do echo "$p"; done > "$STAGE/host_vold.pids"
# Same for installd: the guest starts its own (see gsi_inner.sh).
for p in $(pidof installd 2>/dev/null); do echo "$p"; done > "$STAGE/host_installd.pids"

# Keep a copy of the log on disk: the in-memory buffer is lost when a crash resets the phone.
# Follow the kernel log too: a hard reset or a shutdown request shows up here first.
# The capture is a plain background process, so it does not survive a reboot; this
# starts it again for every run.
pkill -f "dmesg -w" 2>/dev/null
$BB nohup /system/bin/dmesg -w </dev/null >"$STAGE/dmesgwatch.log" 2>&1 &

# The logcat capture that used to live here (streaming -f to guest_logcat.txt) is gone on
# purpose: two of those ran at once, each of them growing its writer backlog in RAM, and the
# pair reached 6.9 GB RSS - which is what starved the phone and made the host's lmkd kill the
# guest's system_server and zygote. The sampled capture above is bounded and enough.
pkill -9 -f "logcat.*guest_logcat" 2>/dev/null
rm -f "$STAGE"/guest_logcat.txt*

# Weaver slots the host's lock screen uses (read from its protector files, 5 bytes: version,
# then the slot as a big-endian int). The guest's credential_guard refuses to write them.
HWS=""
for f in /data/system_de/*/spblob/*.weaver; do
    [ -f "$f" ] || continue
    s=$($BB od -An -tu1 -j1 -N4 "$f" 2>/dev/null | $BB awk '{print $1*16777216+$2*65536+$3*256+$4}')
    [ -n "$s" ] && case ",$HWS," in *",$s,"*) ;; *) HWS="$HWS,$s" ;; esac
done
echo "${HWS#,}" > "$DATA/host_weaver_slots"
log "host weaver slots: ${HWS#,}"
cp -f "$STAGE/gsi_inner.sh" "$DATA/gsi_inner.sh"
[ -f "$STAGE/art_tune.sh" ] && cp -f "$STAGE/art_tune.sh" "$DATA/art_tune.sh" && chmod 755 "$DATA/art_tune.sh"
# [overlay: guest_magisk] The Magisk app (put it at $STAGE/magisk/Magisk.apk) and its native binaries go into the guest's
# /data; guest_magisk.sh (run by gsi_inner.sh) sets up the su daemon from them. Only guest data is written.
if ov_on guest_magisk; then
    if [ -f "$STAGE/magisk/Magisk.apk" ]; then
        rm -rf "$DATA/magisk"; mkdir -p "$DATA/magisk/lib"
        cp -f "$STAGE/magisk/Magisk.apk" "$DATA/magisk/Magisk.apk"
        $BB unzip -o -j "$DATA/magisk/Magisk.apk" 'lib/arm64-v8a/*' -d "$DATA/magisk/lib" >/dev/null 2>&1
        [ -f "$STAGE/guest_magisk.sh" ] && cp -f "$STAGE/guest_magisk.sh" "$DATA/guest_magisk.sh" && chmod 755 "$DATA/guest_magisk.sh"
        log "guest_magisk: $(ls "$DATA/magisk/lib" 2>/dev/null | tr '\n' ' ')"
    else
        log "guest_magisk: $STAGE/magisk/Magisk.apk is missing, no root in the guest"
    fi
fi
cp -f "$STAGE/zygote_exec" "$DATA/zygote_exec"
cp -f "$STAGE/apexinfo" "$DATA/apexinfo"
[ -f "$STAGE/sphalprobe" ] && cp -f "$STAGE/sphalprobe" "$DATA/sphalprobe" && chmod 755 "$DATA/sphalprobe"
[ -f "$STAGE/apexfake" ] && cp -f "$STAGE/apexfake" "$DATA/apexfake" && chmod 755 "$DATA/apexfake"
[ -f "$STAGE/probe.dex" ] && cp -f "$STAGE/probe.dex" "$DATA/probe.dex" && chmod 644 "$DATA/probe.dex"
chmod 755 "$DATA/gsi_inner.sh" "$DATA/zygote_exec" "$DATA/apexinfo"
mkdir -p "$DATA/local/tmp"
[ -f "$STAGE/gsiboot.apk" ] && cp -f "$STAGE/gsiboot.apk" "$DATA/local/tmp/gsiboot.apk" && chmod 644 "$DATA/local/tmp/gsiboot.apk"
# The guest root daemon and its su client run from the guest's own /data/local/tmp.
for f in gsiboot-rootd gsisu guest_rootd.sh resetprop gsigesture; do
    [ -f "$STAGE/$f" ] && cp -f "$STAGE/$f" "$DATA/local/tmp/$f" && chmod 755 "$DATA/local/tmp/$f"
done

# The guest's vold registers "vold" over the host vold in the shared servicemanager, and
# the name is gone once the guest vold is killed: the host system_server then cannot
# commit its boot checkpoint and reboots the phone. Hold the host's binders now so
# gsi_return.sh can put them back.
pkill -x svckeep 2>/dev/null
if [ -x "$STAGE/svckeep" ]; then
    $BB nohup "$STAGE/svckeep" vold android.system.vold.IVold/default installd </dev/null >"$STAGE/svckeep.log" 2>&1 &
    echo $! > "$STAGE/svckeep.pid"
    i=0; while [ $i -lt 20 ] && ! grep -q ready "$STAGE/svckeep.log" 2>/dev/null; do sleep 0.1; i=$((i + 1)); done
    log "host services held: $(grep -c held "$STAGE/svckeep.log")"
else
    log "WARNING: svckeep missing; returning will lose the host vold registration"
fi

# [overlay: net_perm] The kernel decides socket() per uid from a permission store the host fills
# for ITS apps (bit 0x04 = no network). The guest's apps have other uids, so some of them (the
# downloads provider among them) got EPERM on every socket. Keep the bit clear for the guest's
# app uids while it runs; gsi_return.sh puts the host's saved store back.
if ov_on net_perm && [ -x "$STAGE/netperm" ]; then
    [ -f "$STAGE/netperm_host.bin" ] || "$STAGE/netperm" save "$STAGE/netperm_host.bin"
    $BB nohup $BB sh -c 'while true; do [ -f '"$DATA"'/system/packages.list ] && '"$STAGE"'/netperm grantfile '"$DATA"'/system/packages.list; sleep 5; done' </dev/null >/dev/null 2>&1 &
    echo $! > "$STAGE/netperm.pid"
fi

# Remember this shell's session id: every guest process descends from it, and gsi_return.sh
# kills the whole session. The SDK test it uses cannot see a process whose mount is gone,
# and a leftover guest process is not harmless - one later hit a kernel BUG in the seccomp
# path (kernel/seccomp.c:1386, __secure_computing) and hard-rebooted the phone.
awk '{print $6}' /proc/self/stat > "$STAGE/session.sid"
log "session $(cat "$STAGE/session.sid")"
# [safety] Two more things can hard-reboot the phone in the middle of a session, and both
# did: MTK's kernel hang_detect ("reboot,hang_detect") watches for a CPU that stops
# answering for a moment, and Xiaomi's framework native-hang detector reboots when a native
# process stops responding. A first boot of the guest saturates all eight cores, so a stall
# is not exotic - and every reboot loses the temporary root. The kernel one has no switch;
# the framework one does. Park it for the session and let gsi_return.sh put it back: a hang
# then leaves a frozen screen the user reboots by hand instead of a surprise reset.
if [ ! -f "$STAGE/nativehang.saved" ]; then
    : > "$STAGE/nativehang.saved"
    for p in persist.sys.stability.nativehang.enable persist.sys.stability.nativehangII.enable; do
        echo "$p=$(getprop $p)" >> "$STAGE/nativehang.saved"
        setprop $p false 2>/dev/null
    done
    log "native-hang reboot detector parked: $(tr '\n' ' ' < "$STAGE/nativehang.saved")"
fi
# MTK's kernel hang detectors (`hang_detect`, `aee_hangdet`) answer a task that sits in
# uninterruptible sleep with a sysrq warm reset when this property is true. The guest boots
# from a disk image on the same flash, so its own writeback can park one of its threads in
# D state for seconds - and the phone then resets, taking the session and the temporary root
# with it, with nothing in any userspace log to explain it. Parked for the session only.
if [ ! -f "$STAGE/mtkhang.saved" ]; then
    : > "$STAGE/mtkhang.saved"
    for p in persist.sys.sysrqOnAnr_D_state persist.vendor.sysrqOnAnr_D_state persist.sys.stability.hang_detect.enable; do
        v=$(getprop $p)
        [ -n "$v" ] || continue
        echo "$p=$v" >> "$STAGE/mtkhang.saved"
        setprop $p false 2>/dev/null
    done
    if [ -s "$STAGE/mtkhang.saved" ]; then
        log "MTK D-state sysrq detector parked: $(tr '\n' ' ' < "$STAGE/mtkhang.saved")"
    else
        rm -f "$STAGE/mtkhang.saved"
    fi
fi

# [safety 2026-10-26] MTK's AEE daemon is the third thing that hard-reboots this phone.
# When a monitored native process dies, aee_aed64_v2 collects the crash by triggering a WARM
# RESET (boot reason "kernel_panic,sysrq_trigwarmd_crash") so DRAM survives for debugging.
# The guest's system_server IS such a process from the host kernel's point of view, so every
# guest crash took the phone down with it - and the temporary root with it. tombstoned still
# writes the tombstone (the dump is done by crash_dump, not by AEE), so nothing is lost by
# stopping the daemon for the session. gsi_return.sh starts it again; a reboot restores it
# anyway.
# ORDER MATTERS, and getting it wrong cost a second warm reset: stopping the service first
# makes init's onrestart relaunch the REAL binary within the same second, before the mask
# mount exists - and a daemon already running is not affected by a later bind mount. So the
# binaries are hidden first, then the services are stopped, then any survivor is killed.
if [ -x "$STAGE/mask/app_process" ]; then
    # Both partitions: the daemon that warm-reset us runs from /system_ext/bin (a different
    # partition than /vendor/bin, which is all the old glob covered). MediaTek also ships
    # variant names (aee_aedv64_v2, aee_dumpstatev_v2, aeev_v2), hence globs. The plain
    # `aee` launcher is deliberately left alone: it is a helper others exec, and its targets
    # are masked anyway.
    for a in /vendor/bin/aee_aed* /vendor/bin/aee_dumpstate* /vendor/bin/aee_core* \
             /vendor/bin/aeev* /vendor/bin/aee_v2 /vendor/bin/aed* \
             /system_ext/bin/aee_aed* /system_ext/bin/aee_dumpstate* \
             /system_ext/bin/aee_core_forwarder* /system_ext/bin/aee_v2 \
             /system_ext/bin/aed*; do
        [ -e "$a" ] || continue
        grep -q " $a " /proc/mounts && continue
        $BB mount --bind "$STAGE/mask/app_process" "$a" 2>/dev/null &&
            log "AEE binary masked for the session: $a"
    done
fi
# Rewritten on every launch, not cached behind a marker file: a session that was killed
# leaves aee.saved behind, and "if the marker exists, skip" then skipped the parking
# entirely - which is how AEE survived into a session and warm-reset the phone.
if true; then
    : > "$STAGE/aee.saved"
    # Whatever is already running was started from the real binary, so record it and end it.
    for p in $(ps -A -o PID,NAME 2>/dev/null | awk '{print $1" "$2}' | grep -i 'aee' | cut -d' ' -f1); do
        kill -9 "$p" 2>/dev/null && log "AEE process $p killed (started before the mask)"
    done
    # Enumerated from init's own properties: this phone runs aee_aed64_v2 AND aee_aedv64_v2
    # (MediaTek's extra 'v'), and a hardcoded list can never keep up with firmware variants.
    for s in $(getprop | sed -n 's/^\[init\.svc\.\([^]]*aee[^]]*\)\]: \[running\]$/\1/p'); do
        echo "$s" >> "$STAGE/aee.saved"
        setprop ctl.stop "$s" 2>/dev/null
    done
    if [ -s "$STAGE/aee.saved" ]; then
        i=0
        while [ $i -lt 10 ]; do
            left=0
            while read -r s; do [ "$(getprop init.svc.$s)" = "running" ] && left=1; done < "$STAGE/aee.saved"
            [ $left = 0 ] && break
            sleep 0.2; i=$((i + 1))
        done
        # ctl.start/ctl.stop are refused for a service init treats as critical. If one is
        # still alive after ctl.stop, end it by pid; init then leaves it stopped or restarts
        # it into the masked binary below, which is harmless either way.
        while read -r s; do
            [ "$(getprop init.svc.$s)" = "running" ] || continue
            pid=$(getprop init.svc_debug_pid.$s)
            [ -n "$pid" ] && kill -9 "$pid" 2>/dev/null &&
                log "AEE $s (pid $pid) killed: ctl.stop was refused"
        done < "$STAGE/aee.saved"
        log "AEE warm-reset daemon parked: $(tr '\n' ' ' < "$STAGE/aee.saved")"
    else
        log "AEE: no warm-reset daemon running, nothing to park"
        rm -f "$STAGE/aee.saved"
    fi
fi

log "launching guest"
# Log to the host side of the mount namespace so the app can read it afterwards.
$BB unshare -m $BB sh "$DATA/gsi_inner.sh" </dev/null >"$STAGE/takeover.log" 2>&1 &
echo $! > $STAGE/takeover.pid
log "takeover pid $(cat $STAGE/takeover.pid 2>/dev/null) (file $(wc -c < $STAGE/takeover.pid 2>/dev/null) bytes)"

# Bring the guest's UI up once its window manager answers. UI_OVL is the subset of the
# selected overlays that act here (the block below is one single-quoted sh -c argument).
UI_OVL=""
# Every overlay the activator below asks about must be listed here: `want` only sees this
# list. blur_off and wifi_on were missing, so their settings never ran at all (Wi-Fi stayed
# off and the crashing ColorOS blur service was never disabled).
for o in ui_touch blur_off window_blur_off wifi_on skip_setup no_sve gesture_nav no_nfc nfc_on bloat_off perf_tune preinstall_apps deep_doze hyperos_fix; do ov_on $o && UI_OVL="$UI_OVL$o,"; done
$BB sh -c '
BB="'"$BB"'"
want() { case ",'"$UI_OVL"'" in *",$1,"*) return 0 ;; esac; return 1; }
while true; do
    sleep 2
    PID=$(pidof system_server | awk "{print \$1}")
    [ -n "$PID" ] || continue
    # [overlay: hyperos_fix, part 1] HyperOS draws its "app has stopped" dialog with a Xiaomi resource package the guest cannot resolve,
    # and that dialog crashes system_server, so the first app crash (Bluetooth, the Qualcomm phone add-on) took the whole guest down in
    # a loop. Switch error dialogs off as soon as the settings provider answers.
    if want hyperos_fix && [ -z "$HED" ]; then
        $BB nsenter -t $PID -m /system/bin/settings put global hide_error_dialogs 1 2>/dev/null
        [ "$($BB nsenter -t $PID -m /system/bin/settings get global hide_error_dialogs 2>/dev/null)" = 1 ] && HED=1
    fi
    # [overlay: hyperos_fix, part 1b] Crash loops that keep the CPU busy (heat) and SystemUI restarting (flashing wallpaper): the telephony apps
    # (com.android.phone dies with RECEIVER_EXPORTED or RECEIVER_NOT_EXPORTED, the Qualcomm add-on needs a telephony service the guest
    # does not have), Xiaomi Joyose (NullPointer at start), and the Xiaomi SystemUI plugin APK: EVERY plugin in it (MiPlay, volume panel,
    # power menu, control center) throws "lateinit property pluginContext has not been initialized" in SystemUI the moment it loads, so
    # SystemUI restarts about once a second and the SoC reaches 77 C. Without the APK SystemUI is stable and falls back to the plain
    # Android volume panel and power menu. Done once, as soon as the package manager answers, so these never start looping.
    if want hyperos_fix && [ -n "$HED" ] && [ -z "$HFX" ] && $BB nsenter -t $PID -m /system/bin/pm path android >/dev/null 2>&1; then
        for w in com.android.phone com.qti.phone com.xiaomi.joyose miui.systemui.plugin; do
            $BB nsenter -t $PID -m /system/bin/pm disable-user --user 0 $w 2>/dev/null
        done
        # MIUI protects its core packages from pm disable ("Cannot disable miui core packages"), but a single component can be turned
        # off. TrafficManageService (Network Assistant, inside Security Center, process com.miui.securitycenter.remote) crashes about
        # 60 ms after it starts and Android restarts it every second: about 1300 binder transactions per second, half of all CPU time
        # and an SoC at 78 C while the screen was off. Without it: 257 per second, 22 percent CPU, 53 C.
        $BB nsenter -t $PID -m /system/bin/pm disable --user 0 com.miui.securitycenter/com.miui.networkassistant.service.tm.TrafficManageService 2>/dev/null
        $BB nsenter -t $PID -m /system/bin/am force-stop com.android.systemui 2>/dev/null
        HFX=1
    fi
    if $BB nsenter -t $PID -m /system/bin/dumpsys window 2>/dev/null | grep -q mStatusBar; then
        setprop service.bootanim.exit 1
        kill -9 $(pidof bootanimation) 2>/dev/null
        N="$BB nsenter -t $PID -m"
        # The display power controller leaves its ColorFade layer (the screen on/off
        # fade) over the screen, and the guest InputDispatcher then drops every touch
        # as "untrusted, occluded by ColorFade". Turn that check off in the guest
        # settings (the host settings are separate). No apostrophes in this block:
        # it is one single-quoted sh -c argument.
        # [overlay: ui_touch]
        want ui_touch && $N /system/bin/settings put global block_untrusted_touches 0
        # The guest keyguard reports itself showing but never draws, and its invisible
        # NotificationShade window then takes every touch. On the first boot (no lock set
        # up yet) disable the lock screen once; after that leave the setting to the user,
        # who may turn a lock screen on. Dismissing does not change any setting.
        want ui_touch && $N /system/bin/sh -c "[ -f /data/system/.gsiboot_lock_once ] || { cmd lock_settings set-disabled true; touch /data/system/.gsiboot_lock_once; }"
        want ui_touch && $N /system/bin/wm dismiss-keyguard
        # [overlay: blur_off] ColorOS blur service crashes in a loop (a class its framework lacks).
        want blur_off && $N /system/bin/pm disable-user --user 0 com.oplus.blur
        # [overlay: window_blur_off] The Android switch for the blur behind the notification shade, recents and dialogs. On a small GPU
        # it is a real cost: on a Redmi 14C the shade went from 15 to 11 percent janky frames and its 90th percentile frame from 48 to 34 ms.
        want window_blur_off && $N /system/bin/settings put global disable_window_blurs 1
        # [overlay: wifi_on] Wi-Fi is off on the first boot of a fresh userdata, and the one-shot
        # switch below ran before WifiService was ready, so it stayed off for the session. The
        # helper retries until the framework reports it enabled.
        want wifi_on && $N /system/bin/sh -c "/system/bin/sh /data/local/tmp/guest_helpers.sh wifi > /data/wifi_retry.log 2>&1 &"
        # [overlay: skip_setup] The setup wizards relaunch themselves in a loop in the guest:
        # mark it provisioned and turn them off (reversible with pm enable).
        if want skip_setup; then
            $N /system/bin/settings put global device_provisioned 1
            $N /system/bin/settings put secure user_setup_complete 1
            for w in com.google.android.setupwizard com.google.android.pixel.setupwizard com.sec.android.app.SecSetupWizard; do
                $N /system/bin/pm disable-user --user 0 $w 2>/dev/null
            done
        fi
        # [overlay: no_sve] Samsung video engine: crash loop of about 20 starts per second.
        want no_sve && $N /system/bin/pm disable com.sec.sve 2>/dev/null
        # [overlay: no_nfc] The guest NFC service aborts every 90 s (its watchdog finds the
        # host-owned NFC chip unresponsive) and restarts: a crash loop that also costs battery.
        want no_nfc && $N /system/bin/pm disable-user --user 0 com.android.nfc 2>/dev/null
        # [overlay: nfc_on] Samsung NFC is switched off after a fresh userdata and nothing turns it on.
        # The framework answers late right after boot, so retry until the adapter reports it is on.
        # (The nfc overlay prepares the preference file and /data/nfc the service needs.)
        want nfc_on && $N /system/bin/sh -c "( n=0; while [ \$n -lt 20 ]; do
            timeout 20 svc nfc enable > /dev/null 2>&1
            timeout 20 cmd nfc status 2>/dev/null | grep -qi \"is enabled\" && break
            n=\$((n + 1)); sleep 15
        done ) > /dev/null 2>&1 &"
        # [overlay: bloat_off] Google eSIM service (com.google.android.euicc): it needs a Google eSIM stack this
        # phone does not have and crashes at every start, so the crash dialog and the restart loop only cost CPU and
        # battery. Reversible with pm enable. (The Play Store and Partner Setup work once Google Play services are
        # preinstalled, see preinstall_apps, and are left alone.)
        if want bloat_off; then
            for w in com.google.android.euicc; do
                $N /system/bin/pm disable-user --user 0 $w 2>/dev/null
            done
        fi
        # [overlay: perf_tune] Battery: the app freezer for cached apps (a plain setting, reversible
        # from Settings). Animation speed and the refresh rate are deliberately left alone.
        if want perf_tune; then
            $N /system/bin/settings put global cached_apps_freezer enabled
        fi
        # [overlay: deep_doze] Battery: doze (screen-off display state) and deep doze / light
        # doze (device idle) on. Test sessions had switched doze_enabled off; put it back to
        # its default and make sure the idle controller is enabled. (Going to sleep takes
        # about 2.7 s because the guest keyguard answers the screen-off late: not related
        # to doze, tested with doze and with all animations off.)
        if want deep_doze; then
            $N /system/bin/settings delete secure doze_enabled
            $N /system/bin/cmd deviceidle enable all 2>/dev/null
        fi
        # [overlay: gesture_nav] Needs idmap2d (overlay idmap) for the overlay to apply.
        # Samsung SystemUI rewrites navigation_mode to match the overlay that is enabled, so the
        # overlay has to be switched, not the setting. This is only a first-boot default (marker,
        # written once the overlay manager reports the overlay enabled; it refuses the switch for
        # a while after boot, hence the retries). After that nothing is forced: the overlay
        # manager saves the navigation style the user picks in Settings (overlays.xml) and it
        # survives reboots. Forcing it on every boot overrode the gesture-hint choice of the user.
        if want gesture_nav; then
            $N /system/bin/sh -c "( if [ ! -f /data/system/.gsiboot_gesture_once ]; then
                n=0; while [ \$n -lt 24 ]; do
                    cmd overlay enable-exclusive --user 0 --category com.android.internal.systemui.navbar.gestural 2>/dev/null
                    cmd overlay list --user 0 2>/dev/null | grep -q \"x. com.android.internal.systemui.navbar.gestural$\" && { touch /data/system/.gsiboot_gesture_once; break; }
                    n=\$((n + 1)); sleep 5
                done
            fi
            # [overlay: gesture_nav] ColorOS: its Settings gesture switch writes its own
            # navigation_gesture key but leaves navigation_mode at 0 (three buttons), and
            # SystemUI draws the entry/back/recents icons from navigation_mode - the swipes
            # work but the three icons stay on screen. Follow the ColorOS switch: if it says
            # gestures, keep navigation_mode at 2. Switching back to buttons sets
            # navigation_gesture 0, and then nothing is forced.
            n=0; while [ \$n -lt 18 ]; do
                if [ \"\$(settings get secure navigation_gesture)\" != 0 ] && [ \"\$(settings get secure navigation_mode)\" != 2 ]; then
                    settings put secure navigation_mode 2
                fi
                n=\$((n + 1)); sleep 5
            done ) > /dev/null 2>&1 &"
        fi
        # [overlay: hyperos_fix, part 2] HyperOS ships operator onboarding apps (Aura/ironsource: Vodafone, Deutsche Telekom, Hutchison,
        # Orange) that register as HOME activities and make Android show the "open with" chooser instead of a home screen. Turn them off
        # and make MIUI Home the default.
        if want hyperos_fix; then
            for w in $($N /system/bin/pm list packages 2>/dev/null | sed s/package:// | grep -iE "oobe|ironsource|aura"); do
                $N /system/bin/pm disable-user --user 0 $w 2>/dev/null
            done
            $N /system/bin/cmd package set-home-activity --user 0 com.miui.home/com.miui.home.launcher.Launcher 2>/dev/null
            # MIUI Home registers its gesture-navigation input consumer (NavStubView) in gesture mode, and the window manager only allows
            # that for the configured recents component, which is Launcher3 here (not in HyperOS): "createInputConsumer requires
            # INPUT_CONSUMER permission", a crash loop that only shows the wallpaper flashing. Three-button navigation avoids the call.
            $N /system/bin/settings put global force_fsg_nav_bar 0
            $N /system/bin/settings put secure navigation_mode 0
        fi
        # No "svc power stayon": it kept the screen on for the whole session and drained the battery.
        $N /system/bin/input keyevent 224
        $N /system/bin/input keyevent 82
        $N /system/bin/am unlock-user 0
        $N /system/bin/am start -a android.intent.action.MAIN -c android.intent.category.HOME
        $N /system/bin/sh /data/local/tmp/guest_helpers.sh storage
        # Host apps staged by the user (Host apps on the Boot page): install them once the
        # guest package manager answers, in the background so the launcher is not delayed.
        if [ -d /data/hostapps ]; then
            ( for hd in /data/hostapps/*; do
                [ -d "$hd" ] || continue
                set -- "$hd"/*.apk
                [ -f "$1" ] || continue
                $N /system/bin/pm install-multiple -r -g "$@" >/dev/null 2>&1 || \
                    $N /system/bin/pm install -r -g "$1" >/dev/null 2>&1
              done ) &
        fi
        # Put this app inside the guest so it has a "Return to host" button.
        $N /system/bin/pm install -r -g /data/local/tmp/gsiboot.apk 2>/dev/null
        # The guest copy notices it is a guest from this marker (see GuestMode.java).
        $N /system/bin/sh -c "D=/data/user/0/com.gsiboot; if [ -d $D ]; then mkdir -p $D/files; : > $D/files/guest.marker; chown -R $(stat -c %u $D) $D/files 2>/dev/null; fi" 2>/dev/null
        $N /system/bin/sm mount "emulated;0" 2>/dev/null
        touch '"$STAGE"'/guest_up
        # The boot profiles page marks this profile as last successful after the host
        # sees this file (MainActivity.checkBootResult).
        P=$(sed -n "s/^BOOT_PROFILE=//p" '"$STAGE"'/config.env 2>/dev/null | head -n 1)
        [ -n "$P" ] && printf "%s\\n" "$P" > '"$STAGE"'/last_success_profile
        . '"$STAGE"'/common.sh
        record_boot_result success guest_up "Home screen reached"
        break
    fi
done' </dev/null >$STAGE/ui_activator.log 2>&1 &

# [overlay: smooth_ui] The guest never runs init, so the foreground group gets none of the CPU hints a normal boot
# sets: top-app has no utilization floor and is not latency-sensitive, so every animation starts with the CPU at
# its idle frequency and ramps up while frames are already being dropped. A modest floor (15 %) and the
# latency-sensitive flag make the scheduler pick an idle big core and clock up at once. The cgroup files are the
# host's own (shared), so the originals are saved and gsi_return.sh puts them back.
if ov_on smooth_ui; then
    : > "$STAGE/cpuctl_prev"; : > "$STAGE/cpuctl_want"
    # 55 %, not 15: on a phone with 2 big + 6 little cores the little cores are worth about 48 % of a big one (Helio G81: capacity
    # 495 of 1024), so a floor below that keeps the launcher's UI and render threads on a little core, where drawing one frame
    # took 17 ms. Above it the scheduler has to use a big core.
    for kv in "top-app/cpu.uclamp.min:55.00" "top-app/cpu.uclamp.latency_sensitive:1" "foreground/cpu.uclamp.min:55.00"; do
        f="/dev/cpuctl/${kv%%:*}"; v="${kv##*:}"
        [ -w "$f" ] || continue
        echo "$f=$(cat "$f" 2>/dev/null)" >> "$STAGE/cpuctl_prev"
        echo "$v" > "$f" 2>/dev/null && log "smooth_ui: $f = $v"
        # The phone's own power service rewrites these values while the guest runs, so gsi_guard.sh keeps
        # re-applying them (every few seconds, only when they changed) for as long as this file exists.
        echo "$f=$v" >> "$STAGE/cpuctl_want"
    done
    # The MediaTek memory controller (dvfsrc) has a "userspace" governor and nothing in the guest ever raises it, so the DRAM
    # stays at its slowest step (1534 of 3600 MHz). A blur-heavy launcher on the GPU is bandwidth-bound there: the 99th percentile
    # frame and the janky frame count both fall measurably with the floor at the top step. Same save / re-apply / restore path.
    D=/sys/class/devfreq/mtk-dvfsrc-devfreq
    if [ -w "$D/min_freq" ] && [ "$(cat "$D/governor" 2>/dev/null)" = userspace ] && [ -n "$(cat "$D/max_freq" 2>/dev/null)" ]; then
        mx=$(cat "$D/max_freq")
        echo "$D/min_freq=$(cat "$D/min_freq" 2>/dev/null)" >> "$STAGE/cpuctl_prev"
        echo "$mx" > "$D/min_freq" 2>/dev/null && log "smooth_ui: $D/min_freq = $mx"
        echo "$D/min_freq=$mx" >> "$STAGE/cpuctl_want"
    fi
fi

# Dead-man switch: give the phone back whenever the guest launcher dies (zygote crash,
# bad image, or system_server dying long after the UI came up), or when no window
# manager answers within BOOT_TIMEOUT. It used to stop watching once the UI was up, so a
# guest that died at the setup screen left the phone on a dead screen until a reboot.
$BB nohup $BB sh "$STAGE/gsi_guard.sh" </dev/null >/dev/null 2>&1 &

# Thermal control. On this phone CPU throttling is driven by SSRM, which runs inside the
# host framework, and that is stopped for the session; the guest's SSRM is built for other
# hardware. Without it the cores ran flat out until the kernel trip point (105 C within a
# minute of boot). So throttle here: above 88 C on any CPU core or 46 C on the board
# sensor, lower every cluster's frequency cap by 15% (not below 40% of its maximum); once
# the cores are below 75 C and the board below 44 C, raise it by 10% again.
# gsi_return.sh restores the saved caps (a reboot resets them too). As a last resort hand
# the phone back when the board sensor (sys-therm-0) passes 50 C, the battery 45 C, or a
# core stays above 100 C for 30 s. cpu-hw-trip-* zones are trip points that always read
# 105 C, so only real sensors count.
# [overlay: thermal] The CPU throttling below is the overlay; the cut-off after it always runs.
THROTTLE=0
: > "$STAGE/cpufreq_prev"
if ov_on thermal; then
    THROTTLE=1
    for pol in /sys/devices/system/cpu/cpufreq/policy*; do
        echo "$pol=$(cat $pol/scaling_max_freq)" >> "$STAGE/cpufreq_prev"
    done
fi
# The ceiling the throttle loop may raise the caps to. Normally the caps found at session start; with smooth_ui
# (and only while the thermal control above is running) the hardware maximum. The phone starts every session with
# its caps at about 70 % of the hardware maximum (a power-saving profile that nothing in the guest lifts), and a
# realistic animation test showed SystemUI at 4.9 % janky frames / 13 ms median with them against 0.4 % / 5 ms
# without. The kernel still clamps the write to what it allows, and the loop below lowers the caps again when hot.
cp "$STAGE/cpufreq_prev" "$STAGE/cpufreq_top" 2>/dev/null
if [ "$THROTTLE" = 1 ] && ov_on smooth_ui; then
    : > "$STAGE/cpufreq_top"
    for pol in /sys/devices/system/cpu/cpufreq/policy*; do
        echo "$pol=$(cat $pol/cpuinfo_max_freq)" >> "$STAGE/cpufreq_top"
        cat $pol/cpuinfo_max_freq > $pol/scaling_max_freq 2>/dev/null
    done
    log "smooth_ui: CPU frequency caps lifted (now $(for pol in /sys/devices/system/cpu/cpufreq/policy*; do printf '%s ' $(cat $pol/scaling_max_freq); done))"
fi
$BB nohup $BB sh -c '
. /data/local/tmp/gsiboot/common.sh
hotcpu=0
while kill -0 $(cat '"$STAGE"'/takeover.pid 2>/dev/null) 2>/dev/null; do
    hot=; cpumax=0; board=0
    for z in /sys/class/thermal/thermal_zone*; do
        t=$(cat $z/temp 2>/dev/null)
        case "$(cat $z/type 2>/dev/null)" in
            cpu-[0-9]*|cpullc-*) [ "$t" -gt "$cpumax" ] 2>/dev/null && cpumax=$t ;;
            sys-therm-0) board=$t; [ "$t" -gt 50000 ] 2>/dev/null && hot="board $t" ;;
        esac
    done
    [ '"$THROTTLE"' = 1 ] && for pol in /sys/devices/system/cpu/cpufreq/policy*; do
        cap=$(cat $pol/scaling_max_freq); top=$(sed -n "s#^$pol=##p" '"$STAGE"'/cpufreq_top)
        floor=$(( $(cat $pol/cpuinfo_max_freq) * 40 / 100 ))
        if [ "$cpumax" -gt 88000 ] || [ "$board" -gt 46000 ]; then
            new=$(( cap * 85 / 100 )); [ $new -lt $floor ] && new=$floor
        elif [ "$cpumax" -lt 75000 ] && [ "$board" -lt 44000 ] && [ -n "$top" ] && [ "$cap" -lt "$top" ]; then
            new=$(( cap * 110 / 100 )); [ $new -gt $top ] && new=$top
        else
            continue
        fi
        echo $new > $pol/scaling_max_freq 2>/dev/null
    done
    if [ "$cpumax" -gt 100000 ]; then hotcpu=$((hotcpu + 1)); else hotcpu=0; fi
    [ $hotcpu -ge 6 ] && hot="cpu $cpumax for 30 s"
    b=$(cat /sys/class/power_supply/battery/temp 2>/dev/null)
    [ "$b" -gt 450 ] 2>/dev/null && hot="battery $b"
    if [ -n "$hot" ]; then
        echo "$(date) too hot ($hot), reverting" >> '"$STAGE"'/guard.log
        record_boot_result returned overheat "$hot"
        /system/bin/sh '"$STAGE"'/gsi_return.sh >> '"$STAGE"'/guard.log 2>&1
        exit 0
    fi
    sleep 5
done' </dev/null >/dev/null 2>&1 &

log "TAKEOVER LAUNCHED (reverts when the guest dies, or after ${BOOT_TIMEOUT}s without a window manager)"
