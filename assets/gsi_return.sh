#!/system/bin/sh
# Give the phone back to the host OS. Safe to run when the guest is not running.
. /data/local/tmp/gsiboot/common.sh
log() { echo "[return] $*"; }

# Started from the app, the root shell may sit in the app's own mount namespace, where unmounting the session's mounts would
# change nothing for the rest of the system. Do the return in pid 1's namespace (see gsi_switch.sh).
if [ -z "$GSI_NS_DONE" ] && [ "$(readlink /proc/self/ns/mnt)" != "$(readlink /proc/1/ns/mnt)" ]; then
    export GSI_NS_DONE=1
    exec $BB nsenter -t 1 -m -- /system/bin/sh "$STAGE/gsi_return.sh" "$@"
fi

log "1. stop guest and its supervisors"
# The dead-man switch (gsi_switch.sh) would run this script again once the guest is gone.
[ -f "$STAGE/deadman.pid" ] && kill -9 "$(cat "$STAGE/deadman.pid")" 2>/dev/null; rm -f "$STAGE/deadman.pid"
pkill -9 -f gsigesture 2>/dev/null
rm -f "$STAGE/return_request"
for f in zygote_guard.pid takeover.pid; do
    [ -f "$STAGE/$f" ] && kill -9 "$(cat $STAGE/$f)" 2>/dev/null; rm -f "$STAGE/$f"
done
# The "window manager is up" marker belongs to the session that is ending. Left behind, the next launch refuses to start
# ("a previous session left its state behind"): it only recognises the leftovers of a session that ended in a reboot.
rm -f "$STAGE/guest_up" "$STAGE/session_live"
pkill -9 -f gsi_adb_watch 2>/dev/null
pkill -9 -f gsi_touch.sh 2>/dev/null
[ -f "$STAGE/syncer.pid" ] && kill -9 "$(cat $STAGE/syncer.pid)" 2>/dev/null; rm -f "$STAGE/syncer.pid"
pkill -9 -f gsi_syncer.sh 2>/dev/null
# Put the host's network permission store back (gsi_switch.sh, net_perm).
if [ -f "$STAGE/netperm.pid" ]; then
    kill -9 "$(cat "$STAGE/netperm.pid")" 2>/dev/null; rm -f "$STAGE/netperm.pid"
fi
if [ -f "$STAGE/netperm_host.bin" ] && [ -x "$STAGE/netperm" ]; then
    "$STAGE/netperm" restore "$STAGE/netperm_host.bin" && rm -f "$STAGE/netperm_host.bin"
fi
pkill -9 -f 'ctl.stop zygote' 2>/dev/null
pkill -9 -f guest_helpers 2>/dev/null
# The session's thermal control loop, before its CPU caps are restored below.
pkill -9 -f cpufreq_prev 2>/dev/null
# The guest restarts its audioserver in a loop (gsi_inner.sh); stop the loop before the
# audioserver itself, or it starts the guest's again. Its subshell carries the
# gsi_inner.sh command line.
pkill -9 -f gsi_inner.sh 2>/dev/null
pkill -9 -f "audioserver >> /data/audioserver.log" 2>/dev/null
pkill -9 -f "idmap2d >> /data/idmap2d.log" 2>/dev/null
pkill -9 -f "cameraserver >> /data/cameraserver.log" 2>/dev/null
pkill -9 -f /data/local/tmp/idmap.sh 2>/dev/null
pkill -9 -f zygote_exec 2>/dev/null
pkill -9 -x gsiboot-rootd 2>/dev/null
rm -f "$DATA/local/tmp/gsiboot-rootd.sock" "$DATA/local/tmp/gsiboot-rootd.pid" 2>/dev/null
pkill -9 -x dmabuf_dump 2>/dev/null   # the guest's stand-in apexservice (see gsi_inner.sh)
pkill -9 -x system_server 2>/dev/null
pkill -9 -x zygote64 2>/dev/null
pkill -9 -x gsizygote64 2>/dev/null   # the guard renames the guest zygote (see gsi_guard.sh)
kill -9 $(pidof surfaceflinger) $(pidof bootanimation) $(pidof wificond) $(pidof idmap2d) $(pidof cameraserver) 2>/dev/null
# Only the GUEST's audioserver (the host copies have config.env under their root, the guest's data has none): killing
# the host's stand-in makes init restart audioserver, which restarts the vendor audio HAL, which restarts audioserver...
AUDIO_RESTORE=0
for p in $(pidof audioserver); do
    [ -e "/proc/$p/root/data/local/tmp/gsiboot/config.env" ] || kill -9 "$p" 2>/dev/null
done
# Everything else the guest started: app processes forked by the guest zygote (the
# persistent com.android.phone, Bluetooth, NFC) outlive its system_server, and they stay
# registered in the shared servicemanager. The restarted host system_server then called
# the guest's ITelephony ("Parcel data not fully consumed"), crashed in a loop, and Rescue
# Party rebooted the phone. A guest process sees the guest's /system as its root, so
# kill every process whose root reports a different SDK than this (host) /system.
HOST_SDK=$(sed -n 's/^ro.build.version.sdk=//p' /system/build.prop)
for p in /proc/[0-9]*; do
    sdk=$(sed -n 's/^ro.build.version.sdk=//p' "$p/root/system/build.prop" 2>/dev/null)
    [ -n "$sdk" ] && [ "$sdk" != "$HOST_SDK" ] && kill -9 "${p#/proc/}" 2>/dev/null
done
# The SDK test cannot see a process whose mount namespace is already gone, and a survivor is
# not harmless: one left over from a session later hit "kernel BUG at kernel/seccomp.c:1386"
# (__secure_computing) and the phone hard-rebooted, losing the temporary root. Everything the
# session started lives in one session id, written by gsi_switch.sh before the guest launched.
if [ -f "$STAGE/session.sid" ]; then
    SID=$(cat "$STAGE/session.sid" 2>/dev/null)
    killed=0
    # svckeep (started by gsi_switch.sh in this same session) must survive the sweep: it is the only
    # thing that can give the host vold/installd their servicemanager names back below. Killing it
    # left the host without "vold", so its system_server stalled and the phone rebooted itself.
    KEEPPID=$(cat "$STAGE/svckeep.pid" 2>/dev/null)
    if [ -n "$SID" ]; then
        for p in /proc/[0-9]*; do
            q=${p#/proc/}
            [ "$q" = "$$" ] && continue
            [ -n "$KEEPPID" ] && [ "$q" = "$KEEPPID" ] && continue
            sid=$(awk '{print $6}' "$p/stat" 2>/dev/null)
            if [ -n "$sid" ] && [ "$sid" = "$SID" ] && kill -9 "$q" 2>/dev/null; then
                killed=$((killed + 1))
            fi
        done
    fi
    log "session $SID: killed $killed leftover process(es)"
    rm -f "$STAGE/session.sid"
fi
sleep 1
# The guest vold outlives the launcher and keeps every APEX loop pinned (unmounting lazily
# is not enough while it holds the mounts); only the host vold recorded at takeover stays.
# A pid that is missing from the record is not enough to kill it: the record is written at takeover, and a stale or
# absent one (a return run outside a session) used to kill the live host vold - a critical service, so init rebooted
# the phone ("vold-failed", 2026-10-27). The host's processes have config.env under their root, the guest's do not.
for p in $(pidof vold); do
    grep -qx "$p" "$STAGE/host_vold.pids" 2>/dev/null && continue
    [ -e "/proc/$p/root/data/local/tmp/gsiboot/config.env" ] && continue
    kill -9 "$p" 2>/dev/null
done
for p in $(pidof installd); do
    grep -qx "$p" "$STAGE/host_installd.pids" 2>/dev/null && continue
    [ -e "/proc/$p/root/data/local/tmp/gsiboot/config.env" ] && continue
    kill -9 "$p" 2>/dev/null
done
# Give the host vold its servicemanager names back (see svckeep.c), before the host
# system_server starts and commits its boot checkpoint.
if [ -f "$STAGE/svckeep.pid" ]; then
    SK=$(cat "$STAGE/svckeep.pid")
    if kill -USR1 "$SK" 2>/dev/null; then
        i=0; while [ $i -lt 30 ] && kill -0 "$SK" 2>/dev/null; do sleep 0.1; i=$((i + 1)); done
        log "host services: $(grep re-added "$STAGE/svckeep.log" | tr '\n' ' ')"
    fi
    rm -f "$STAGE/svckeep.pid"
fi
# NOTE: "service check" prints "not found" when a name is missing, so match ": found" exactly.
# vold is a critical init service: restarting it (ctl.restart vold) makes init reboot the phone
# ("reboot,vold-fcoldd"), so it is NEVER restarted here. Only svckeep (above) can give the host vold
# its name back; if it could not, say so loudly. installd is not critical and can be restarted.
if ! service check vold 2>/dev/null | grep -q ': found'; then
    log "WARNING: the host vold name is missing (svckeep did not restore it). The host UI will stall and the phone will reboot itself; this session's svckeep.log:"
    tail -n 5 "$STAGE/svckeep.log" 2>/dev/null | while read -r l; do log "  $l"; done
fi
if ! service check installd 2>/dev/null | grep -q ': found'; then
    log "installd is not registered; restarting it so it registers again"
    setprop ctl.restart installd 2>/dev/null
    i=0; while [ $i -lt 100 ] && ! service check installd 2>/dev/null | grep -q ': found'; do sleep 0.1; i=$((i + 1)); done
    service check installd 2>/dev/null | grep -q ': found' && log "installd registered again" || log "WARNING: installd still not registered"
fi

# smooth_ui (gsi_switch.sh): the foreground group's CPU boost values are the host's own, put them back.
rm -f "$STAGE/cpuctl_want"   # stops the guard re-applying the boost before the originals go back
if [ -f "$STAGE/cpuctl_prev" ]; then
    while IFS== read -r f v; do
        [ -n "$f" ] && echo "$v" > "$f" 2>/dev/null
    done < "$STAGE/cpuctl_prev"
    log "smooth_ui: foreground CPU boost values restored"
    rm -f "$STAGE/cpuctl_prev"
fi
rm -f "$STAGE/cpufreq_top"
# CPU frequency caps lowered by the session's thermal control (gsi_switch.sh).
if [ -f "$STAGE/cpufreq_prev" ]; then
    while IFS== read -r pol cap; do
        [ -n "$cap" ] && echo "$cap" > "$pol/scaling_max_freq" 2>/dev/null
    done < "$STAGE/cpufreq_prev"
    rm -f "$STAGE/cpufreq_prev"
fi

# Keep the guest's own log before the image goes away. When the guest's system_server
# dies, its logd dies with it and the crash log is the only evidence of why: gsi_inner.sh
# keeps a copy inside the image (see the logcat line before exec zygote_exec).
for f in "$DATA/gsiboot_guest_log.txt" "$STAGE/data/gsiboot_guest_log.txt"; do
    if [ -f "$f" ]; then
        cp -f "$f" "$STAGE/guest_own_log.txt" 2>/dev/null && log "guest log kept: $(wc -l < "$STAGE/guest_own_log.txt" 2>/dev/null) lines"
        break
    fi
done

# Keep the guest's crash evidence too: native crashes land in $DATA/tombstones and the
# framework keeps system_server's own last words in $DATA/system/dropbox. Both live in the
# guest image and disappear with the session.
if [ -d "$DATA/tombstones" ]; then
    rm -rf "$STAGE/guest_tombstones"; mkdir -p "$STAGE/guest_tombstones" 2>/dev/null
    cp -f "$DATA/tombstones"/* "$STAGE/guest_tombstones/" 2>/dev/null
    n=$(ls "$STAGE/guest_tombstones" 2>/dev/null | wc -l)
    [ "$n" -gt 0 ] && log "guest tombstones kept: $n in guest_tombstones/"
fi
if [ -d "$DATA/system/dropbox" ]; then
    rm -rf "$STAGE/guest_dropbox"; mkdir -p "$STAGE/guest_dropbox" 2>/dev/null
    ls -t "$DATA/system/dropbox" 2>/dev/null | head -40 | while read -r f; do
        cp -f "$DATA/system/dropbox/$f" "$STAGE/guest_dropbox/" 2>/dev/null
    done
    n=$(ls "$STAGE/guest_dropbox" 2>/dev/null | wc -l)
    [ "$n" -gt 0 ] && log "guest dropbox kept: $n files in guest_dropbox/"
fi

log "2+3. restore the host's /data trees and unmount the guest tree"
cleanup_mounts
# Did the host's app data survive the session? Since guest_only_data the guest writes only
# into its own image and no host path is bridged, so this should always report intact; any
# missing entry now means something outside the guest touched /data, and it is worth knowing.
# Compare with the manifest gsi_prepare.sh wrote before the session.
host_data_check() {
    label=$1; path=$2
    old="$STAGE/host_manifest_$label"
    [ -s "$old" ] || { log "host $label: no manifest from this boot"; return 0; }
    ls -1 "$path" 2>/dev/null | sort > "$STAGE/host_now_$label"
    lost=$(grep -vxf "$STAGE/host_now_$label" "$old" 2>/dev/null | grep -v '^$')
    if [ -n "$lost" ]; then
        echo "$lost" > "$STAGE/HOST_DATA_LOST_$label"
        log "!!! HOST DATA LOST ($label, $path): $(echo "$lost" | wc -l) entries, e.g. $(echo "$lost" | head -3 | tr '\n' ' ')"
    else
        log "host $label intact ($path, $(wc -l < "$STAGE/host_now_$label") entries)"
        rm -f "$STAGE/HOST_DATA_LOST_$label"
    fi
}
host_data_check ce /data/user/0
host_data_check de /data/user_de/0
host_data_check app /data/app
# [safety 2026-10-25] The package database must come back exactly as it went in. If a host
# PackageManagerService ran while /data/app was bridged, it reconciled the host's packages
# against the guest's code and rewrote this file; the next host boot then deletes the real
# APKs of everything it dropped. Put the pre-session copy back and say so.
if [ -f "$STAGE/host_packages_backup.xml" ]; then
    now=$(md5sum /data/system/packages.xml 2>/dev/null | cut -d' ' -f1)
    was=$(cat "$STAGE/host_packages.md5" 2>/dev/null)
    if [ -n "$was" ] && [ "$now" != "$was" ]; then
        # Only a LOST package justifies putting the old file back. Restoring on any
        # difference silently undid installs made just before the session (the GsiBoot APK
        # itself disappeared this way), because the backup is taken when the session starts.
        grep -o 'name="[^"]*"' "$STAGE/host_packages_backup.xml" 2>/dev/null | sort -u > "$STAGE/pkg_before.txt"
        grep -o 'name="[^"]*"' /data/system/packages.xml 2>/dev/null | sort -u > "$STAGE/pkg_now.txt"
        missing=$(grep -c -v -x -F -f "$STAGE/pkg_now.txt" "$STAGE/pkg_before.txt" 2>/dev/null)
        rm -f "$STAGE/pkg_before.txt" "$STAGE/pkg_now.txt"
        if [ "${missing:-0}" -gt 0 ]; then
            cp -f "$STAGE/host_packages_backup.xml" /data/system/packages.xml 2>/dev/null
            chown system:system /data/system/packages.xml 2>/dev/null
            chmod 644 /data/system/packages.xml 2>/dev/null
            log "!! the host package database lost $missing package(s) during the session; restored the pre-session copy"
        else
            log "host package database changed but nothing was lost; keeping the newer file"
        fi
    else
        log "host package database unchanged"
    fi
    rm -f "$STAGE/host_packages_backup.xml" "$STAGE/host_packages.md5"
fi
rm -f "$STAGE/session_open"
# [overlay: host_tombstone_quiet] put back the host crash dumps gsi_prepare.sh moved aside
# (the MIUI crash reporter cannot parse their newer header and restart-looped on them).
if [ -d "$STAGE/host_tombstones_held" ]; then
    back=0
    for t in "$STAGE/host_tombstones_held"/tombstone_*; do
        [ -f "$t" ] || continue
        mv "$t" /data/miuilog/stability/nativecrash/tombstones/ 2>/dev/null && back=$((back + 1))
    done
    rmdir "$STAGE/host_tombstones_held" 2>/dev/null
    [ "$back" -gt 0 ] && log "host crash reporter: put back $back dump(s)"
fi
# [safety] The guest's RecoverySystemService writes the bootloader control block into the
# misc partition when system_server thinks internal storage is broken ("--prompt_and_wipe_data
# --reason=failed to prepare internal storage for system user"). gsi_inner.sh masks that
# device, but check the real one anyway: if a recovery/wipe command is sitting there, the
# next reboot would boot recovery and ask to wipe data. Keep a copy, then clear it - nothing
# else on a phone that is not applying an update uses this block.
if [ -b /dev/block/by-name/misc ] && \
   dd if=/dev/block/by-name/misc bs=2048 count=1 2>/dev/null | grep -qa "prompt_and_wipe_data\|boot-recovery"; then
    mkdir -p "$STAGE/bcb_backup"
    dd if=/dev/block/by-name/misc of="$STAGE/bcb_backup/misc_$(date +%H%M%S).bin" bs=4096 count=1 2>/dev/null
    dd if=/dev/zero of=/dev/block/by-name/misc bs=4096 count=1 2>/dev/null
    sync
    log "!! the guest had left a recovery/wipe boot command on the misc partition; cleared it (copy in bcb_backup)"
fi
detach_loops_for system.raw
detach_loops_for "$STAGE/images/"
detach_loops_for userdata.img
detach_loops_for "$STAGE/userdata/"
detach_loops_for "$STAGE/apex_cache/"

setprop debug.ld.all "" 2>/dev/null
if [ -f "$STAGE/bpf_pinned" ]; then
    while read -r f; do [ -n "$f" ] && rm -f "$f"; done < "$STAGE/bpf_pinned"
    rm -f "$STAGE/bpf_pinned"
fi
# [overlay: block_guard] The boot partitions were made read-only for the session (gsi_switch.sh); make them writable again.
if [ -s "$STAGE/block_guard.list" ]; then
    while read -r d; do
        [ -n "$d" ] && $BB blockdev --setrw "$d" 2>/dev/null
    done < "$STAGE/block_guard.list"
    log "block_guard: $(wc -l < "$STAGE/block_guard.list") devices writable again"
    rm -f "$STAGE/block_guard.list"
fi
log "3b. restore the host's Android version properties"
if [ -f "$STAGE/props_prev" ]; then
    while IFS== read -r k v; do
        [ -n "$k" ] || continue
        if [ -n "$v" ]; then "$RP" -n "$k" "$v" 2>/dev/null; else "$RP" -d "$k" 2>/dev/null; fi
    done < "$STAGE/props_prev"
    rm -f "$STAGE/props_prev"
fi
restore_host_props
log "sdk is now $(getprop ro.build.version.sdk)"

# The guest created its own netd networks (100 and up); the host's connectivity service starts
# numbering at 100 again and its networkCreate would fail with "File exists". Drop them first.
for n in $(seq 100 130); do
    # -k: `timeout` alone sends SIGTERM, and a blocked ndc ignores it - the return then sat
    # here for minutes with the host's UI still down.
    $BB timeout -k 1 3 ndc network destroy $n >/dev/null 2>&1
done
if [ -f "$STAGE/clock_prev" ]; then
    read -r t0 u0 < "$STAGE/clock_prev"
    u1=$(cut -d. -f1 /proc/uptime)
    if [ -n "$t0" ] && [ -n "$u0" ]; then
        want=$((t0 + u1 - u0))
        now=$(date +%s)
        diff=$((now - want)); [ $diff -lt 0 ] && diff=$((0 - diff))
        if [ $diff -gt 60 ]; then date -s "@$want" >/dev/null 2>&1 && log "wall clock was off by ${diff}s; restored"; fi
    fi
    rm -f "$STAGE/clock_prev"
fi
# [safety 2026-10-25] Remove the stand-ins that kept init from restarting the host framework.
# Each path can carry MORE THAN ONE bind mount (a session that was started over the leftover
# of an earlier one stacks a second stand-in), and a single umount then just removes the top
# layer: the file still reads as the 111-byte stand-in, init cannot exec app_process64, and
# the host comes back with zygote `stopped` and no UI. Unmount until the path is clean.
for b in /system/bin/app_process64 /system/bin/app_process32 /system/bin/app_process; do
    n=0
    while [ $n -lt 8 ] && grep -q " $b " /proc/mounts; do
        $BB umount "$b" 2>/dev/null || $BB umount -l "$b" 2>/dev/null || break
        n=$((n + 1))
    done
    [ "$n" != 0 ] && log "host framework unmasked: $b ($n layer(s))"
done
# The host audioserver masked for the session (gsi_switch.sh): unmask it and end the stand-in so init
# relaunches the real daemon.
if grep -q ' /system/bin/audioserver ' /proc/mounts 2>/dev/null; then
    n=0
    while [ $n -lt 8 ] && grep -q ' /system/bin/audioserver ' /proc/mounts; do
        $BB umount /system/bin/audioserver 2>/dev/null || break
        n=$((n + 1))
    done
    log "host audioserver unmasked ($n layer(s))"
    # The stand-in is NOT killed here any more. Killing it makes init "restart" audioserver, and audioserver.rc
    # answers a restart with `restart vendor.audio-hal*` while the MTK HAL rc answers that with
    # `restart audioserver`: a storm of HAL restarts that raced the host system_server's first audio calls.
    # audio_restore (section 4) ends it with a plain stop instead, which audioserver.rc handles cleanly.
    AUDIO_RESTORE=1
fi
# AEE binaries masked for the session (see gsi_switch.sh): put the real daemons back.
# Both partitions: gsi_switch.sh masks /vendor/bin/aee* and /system_ext/bin/aee_* (the
# daemon that actually warm-resets this phone lives in system_ext).
for b in $(grep -E ' /(vendor|system_ext)/bin/(aee|aed)' /proc/mounts 2>/dev/null | awk '{print $2}'); do
    n=0
    while [ $n -lt 8 ] && grep -q " $b " /proc/mounts; do
        $BB umount "$b" 2>/dev/null || break
        n=$((n + 1))
    done
    [ "$n" != 0 ] && log "AEE binary unmasked: $b ($n layer(s))"
done
rm -rf "$STAGE/mask" 2>/dev/null

log "4. host display and services"
# The host audio stack, BEFORE the host framework: its system_server calls AudioFlinger while it starts, and on the
# Redmi Note 14 it sat 69 s in AudioService.<init> (watchdog: "Blocked in handler on main thread") whenever the audio HAL
# was still bouncing - then zygote's `onrestart restart audioserver` set off the HAL restart storm (six HAL segfaults
# in 1.5 s, Dolby spatializer getParams) and the repeated system_server deaths made Android's crash recovery reboot the
# phone ("reboot,rollback_stcold_install"). Ordered restart, as audioserver.rc does for VTS: `stop` fires its
# "stopped" rule (stop + start every audio HAL, no onrestart), `start` brings the real daemon up.
audio_state() {
    af=no
    $BB timeout -k 1 3 service check media.audio_flinger 2>/dev/null | grep -q ': found' && af=found
    echo "audioserver=$(getprop init.svc.audioserver) hal=$(getprop init.svc_debug_pid.vendor.audio-hal-aidl) af=$af"
}
audio_restore() {
    log "audio before: $(audio_state)"
    setprop ctl.stop audioserver 2>/dev/null
    i=0
    while [ $i -lt 20 ] && [ "$(getprop init.svc.audioserver)" != stopped ]; do sleep 0.5; i=$((i + 1)); done
    # the stand-in, should init not have ended it
    for p in $(pidof audioserver); do
        [ -e "/proc/$p/root/data/local/tmp/gsiboot/config.env" ] && kill -9 "$p" 2>/dev/null
    done
    sleep 3                      # the HALs the "stopped" rule restarts
    setprop ctl.start audioserver 2>/dev/null
    # settled = the real daemon running, AudioFlinger registered, and the HAL not restarted for 4 s
    last=""; stable=0; i=0
    while [ $i -lt 60 ]; do
        sleep 0.5; i=$((i + 1))
        hal=$(getprop init.svc_debug_pid.vendor.audio-hal-aidl)
        if [ "$hal" = "$last" ]; then stable=$((stable + 1)); else stable=0; last="$hal"; fi
        if [ "$(getprop init.svc.audioserver)" = running ] && [ $stable -ge 8 ] && [ "$(audio_state | sed 's/.*af=//')" = found ]; then
            log "audio settled after $((i / 2)) s: $(audio_state)"
            return 0
        fi
    done
    log "WARNING: audio did not settle in 30 s: $(audio_state)"
    return 1
}
# ctl.start is a setprop into init's property space and is refused while SELinux is
# Enforcing. A session can leave the phone Enforcing, and then these calls fail silently:
# the host's zygote and SurfaceFlinger stay stopped and the phone looks dead (black screen,
# shell still works) until it is rebooted. Force permissive for the restore itself; the
# mode the phone had before the session is put back below.
setenforce 0 2>/dev/null
setprop ctl.start surfaceflinger
if [ "$AUDIO_RESTORE" = 1 ]; then
    # one retry: a second clean stop/start is cheap, a host system_server that boots into a wedged audio stack is not
    audio_restore || audio_restore
fi
setprop ctl.start zygote
i=0
while [ $i -lt 40 ] && [ "$(getprop init.svc.zygote)" != running ]; do
    setprop ctl.start zygote 2>/dev/null
    sleep 0.5; i=$((i + 1))
done
[ "$(getprop init.svc.zygote)" = running ] && log "host zygote running" || log "WARNING: host zygote did not start; hold power to reboot"
# A 64+32 bit host also has a 32-bit zygote the host's system_server waits for ("Got error connecting to zygote" in a loop, no UI).
# Starting "zygote" alone leaves it in "restarting" (Redmi 14C: the host UI never came back until it was started by hand).
if [ -n "$(getprop init.svc.zygote_secondary)" ]; then
    i=0
    while [ $i -lt 20 ] && [ "$(getprop init.svc.zygote_secondary)" != running ]; do
        setprop ctl.start zygote_secondary 2>/dev/null
        sleep 0.5; i=$((i + 1))
    done
    log "host zygote_secondary: $(getprop init.svc.zygote_secondary)"
fi
for s in audioserver cameraserver media media.extractor media.metrics media.codec wificond imsd; do
    setprop ctl.start $s 2>/dev/null
done
# [safety] give the native-hang reboot detector back (gsi_switch.sh parked it for the session
# so a stall could not hard-reboot the phone and cost the temporary root).
if [ -f "$STAGE/nativehang.saved" ]; then
    while IFS== read -r p v; do
        [ -n "$p" ] && [ -n "$v" ] && setprop "$p" "$v" 2>/dev/null
    done < "$STAGE/nativehang.saved"
    log "native-hang detector restored: $(tr '\n' ' ' < "$STAGE/nativehang.saved")"
    rm -f "$STAGE/nativehang.saved"
fi
# MTK's D-state sysrq detector back to the value the phone booted with.
if [ -f "$STAGE/mtkhang.saved" ]; then
    while IFS== read -r p v; do
        [ -n "$p" ] && [ -n "$v" ] && setprop "$p" "$v" 2>/dev/null
    done < "$STAGE/mtkhang.saved"
    log "MTK D-state detector restored: $(tr '\n' ' ' < "$STAGE/mtkhang.saved")"
    rm -f "$STAGE/mtkhang.saved"
fi
# [safety 2026-10-26] give MTK's AEE crash daemon back (gsi_switch.sh stops it for the session
# so a guest crash cannot warm-reset the phone).
if [ -f "$STAGE/aee.saved" ]; then
    while read -r s; do
        [ -n "$s" ] && setprop ctl.start $s 2>/dev/null
    done < "$STAGE/aee.saved"
    log "AEE daemon restored: $(tr '\n' ' ' < "$STAGE/aee.saved")"
    rm -f "$STAGE/aee.saved"
fi
# Back to Enforcing. The saved value is not enough on its own: when an earlier session did
# not get to restore it, it reads "Permissive" and the phone would stay permissive for good,
# so the mode the kernel booted with decides too (a user who really runs permissive sets
# ro.boot.selinux=permissive or disables it deliberately).
prev=$(cat "$STAGE/selinux_prev" 2>/dev/null)
boot=$(getprop ro.boot.selinux 2>/dev/null)
if [ "$prev" = Enforcing ] || [ "$boot" = enforcing ] || { [ -z "$prev" ] && [ "$boot" != permissive ]; }; then
    setenforce 1 2>/dev/null && log "SELinux back to Enforcing"
fi
rm -f "$STAGE/selinux_prev"
# The guard or the thermal monitor records the reason it returned first; when the user
# simply asks for the host back there is no result for this attempt yet.
record_boot_result returned host_return "returned to host"
log "SELinux: $(getenforce 2>/dev/null)"
log "done; if the screen stays black, hold power to reboot (nothing was flashed)"
