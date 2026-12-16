#!/system/bin/sh
# Shared helpers for every GsiBoot script. Sourced, never run directly.
STAGE=/data/local/tmp/gsiboot
ROOTFS=$STAGE/rootfs
DATA=$STAGE/data
SYSTEM_IMG=$STAGE/system.raw
USERDATA_IMG=$STAGE/userdata.img

# Defaults, overridable from the app through config.env.
SHARE_MEDIA=0        # 1 = bind the host's /data/media into the guest
BOOT_TIMEOUT=300     # seconds before the guard reverts to One UI
SELINUX_PERMISSIVE=1
# How an older GSI gets a binder stack that the host's servicemanager understands:
#   host = use the host's libbinder/libbinder_ndk (+ the two libs they need)
#   shim = keep the image's libbinder, only add the one missing NDK symbol
#   none = leave the image alone
BINDER_LIBS=host
[ -f "$STAGE/config.env" ] && . "$STAGE/config.env"
# [overlay: image_binder] Image newer than the host (ColorOS 17 / Android 17 on an Android 16 host):
# its own libbinder/libc++ are the newer ones; the host's lack symbols the image needs.
case ",${OVERLAYS-}," in *,image_binder,*) BINDER_LIBS=none ;; esac

BB=$STAGE/busybox
[ -x "$BB" ] || BB=$(which busybox 2>/dev/null)
[ -x "$BB" ] || BB=/data/adb/ksu/bin/busybox
[ -x "$BB" ] || BB=$(find /data/adb -name busybox 2>/dev/null | head -n 1)
# Last resort only; the app downloads a static BusyBox so this is normally unused.
[ -x "$BB" ] || BB=$(which toybox 2>/dev/null)
RP=$(which resetprop 2>/dev/null)
[ -x "$RP" ] || RP=/data/adb/ksu/bin/resetprop
# No manager: the app stages its own resetprop, which edits the property area
# directly through the temporary-root shell (same interface for the scripts).
[ -x "$RP" ] || RP=$STAGE/resetprop
export BB RP STAGE ROOTFS DATA

is_mounted() { grep -q " $1 " /proc/mounts 2>/dev/null; }

# Records the outcome of the current boot attempt for the app's diagnostics page and
# appends a compact line to the persistent boot history. The first result for an attempt
# wins (a successful boot is not overwritten by the later return), unless force is 1.
record_boot_result() {
    _r=$1; _reason=$2; _detail=$3; _force=${4:-}
    _stage=${STAGE:-/data/local/tmp/gsiboot}
    _attempt=$(cat "$_stage/boot_attempt" 2>/dev/null)
    [ -n "$_attempt" ] || _attempt=$(date +%s)
    if [ -z "$_force" ] && [ -s "$_stage/boot_result_attempt" ]; then
        case "$(cat "$_stage/boot_result_attempt" 2>/dev/null)" in
            "$_attempt":*) return 0 ;;
        esac
    fi
    _profile=$(sed -n 's/^BOOT_PROFILE=//p' "$_stage/config.env" 2>/dev/null | head -n 1)
    _now=$(date +%s)
    _clean=$(printf '%s' "$_detail" | tr '\n\r|' '   ')
    printf 'result=%s\nreason=%s\ndetail=%s\nprofile=%s\nattempt=%s\ntime=%s\n' \
        "$_r" "$_reason" "$_clean" "$_profile" "$_attempt" "$_now" > "$_stage/boot_result.env.tmp" &&
        mv -f "$_stage/boot_result.env.tmp" "$_stage/boot_result.env"
    printf '%s|%s|%s|%s|%s\n' "$_now" "$_r" "$_reason" "$_profile" "$_clean" >> "$_stage/boot_history.txt"
    tail -n 100 "$_stage/boot_history.txt" > "$_stage/boot_history.tmp" 2>/dev/null &&
        mv -f "$_stage/boot_history.tmp" "$_stage/boot_history.txt"
    printf '%s:%s\n' "$_attempt" "$_reason" > "$_stage/boot_result_attempt"
    chmod 644 "$_stage/boot_result.env" "$_stage/boot_history.txt" "$_stage/boot_result_attempt" 2>/dev/null
}


# fs_type_of <file> -> "ext4" or "erofs", from the superblock magic at offset 1024.
# EROFS stores 0xE0F5E1E2 there; ext2/3/4 has its 0xEF53 magic at offset 1080.
fs_type_of() {
    m=$($BB dd if="$1" bs=1 skip=1024 count=4 2>/dev/null | $BB od -An -tx1 | $BB tr -d ' ')
    case "$m" in e2e1f5e0) echo erofs ;; *) echo ext4 ;; esac
}

# Overlay library (assets/overlay_library.txt): OVERLAYS in config.env is the comma-separated
# list of fixes the user selected in the app. ov_on <id> is true when <id> is selected.
# OVERLAYS unset (an older config.env, or manual use) means everything is on; the app always
# writes it, and an empty value means no fix at all.
ov_on() {
    [ -z "${OVERLAYS+x}" ] && return 0
    case ",$OVERLAYS," in *",$1,"*) return 0 ;; esac
    return 1
}

set_prop() {
    if [ -x "$RP" ]; then "$RP" "$1" "$2" 2>/dev/null || true
    else setprop "$1" "$2" 2>/dev/null || true; fi
}

# Loop nodes: the minor numbers depend on the kernel's loop.max_part.
ensure_loop_nodes() {
    mp=$(cat /sys/module/loop/parameters/max_part 2>/dev/null || echo 0)
    mult=$((mp + 1))
    for i in $(seq 0 299); do
        [ -b /dev/block/loop$i ] || mknod /dev/block/loop$i b 7 $((i * mult)) 2>/dev/null
        [ -b /dev/loop$i ] || mknod /dev/loop$i b 7 $((i * mult)) 2>/dev/null
    done
}

# attach_loop <file> -> prints the loop device
attach_loop() {
    dev=$($BB losetup -f 2>/dev/null) || return 1
    $BB losetup "$dev" "$1" 2>/dev/null || return 1
    echo "$dev"
}

# Undo everything gsi_prepare.sh mounts, so a new attempt never builds on leftovers
# (a half-unmounted tree from a previous run gave a guest with 18 of 36 APEXes, an
# empty linker config and a stale lib64 overlay). Safe to call when nothing is mounted.
cleanup_mounts() {
    # Only undo our own bridges: those are mounted from the guest's userdata loop device.
    # A /data/* mount that is not on a loop device belongs to the host; never touch it.
    for d in data app app-staging user user_de dalvik-cache misc/profiles misc_ce misc_de; do
        if grep " /data/$d " /proc/mounts 2>/dev/null | grep -q '^/dev/block/loop'; then
            $BB umount "/data/$d" 2>/dev/null || $BB umount -l "/data/$d" 2>/dev/null
        fi
    done
    # Stand-ins that kept init from restarting the host framework (gsi_prepare.sh).
    for b in /system/bin/app_process64 /system/bin/app_process32 /system/bin/app_process; do
        is_mounted "$b" && $BB umount "$b" 2>/dev/null
    done
    for m in $(awk -v r="$ROOTFS" '$2 ~ "^"r {print $2}' /proc/mounts 2>/dev/null | sort -r); do
        $BB umount -l "$m" 2>/dev/null
    done
    is_mounted "$ROOTFS" && $BB umount -l "$ROOTFS" 2>/dev/null
    # The copies of the host's /mnt subtrees that gsi_prepare.sh keeps under $STAGE/mnthold. They are
    # bind mounts that still share mount propagation with the originals, so a plain umount would also
    # unmount the HOST's /mnt/vendor/*, /mnt/product/* ... : make them private first, then detach.
    # (Skipping this is why every return left "mounts from an earlier attempt" behind and the next start
    # refused to run.)
    if grep -q " $STAGE/mnthold" /proc/mounts 2>/dev/null; then
        $BB mount --make-rprivate "$STAGE/mnthold" 2>/dev/null
        for m in $(awk -v r="$STAGE/mnthold" '$2 == r || index($2, r "/") == 1 {print $2}' /proc/mounts 2>/dev/null | sort -r); do
            $BB umount -l "$m" 2>/dev/null
        done
    fi
    is_mounted "$DATA" && $BB umount -l "$DATA" 2>/dev/null
    is_mounted "$STAGE/ovl" && $BB umount -l "$STAGE/ovl" 2>/dev/null
    is_mounted "$STAGE/vetc" && $BB umount -l "$STAGE/vetc" 2>/dev/null
    # Only loops whose backing file lives in our stage directory, and by the kernel's own
    # record: busybox `losetup -a` truncates long backing paths, so a grep on its output
    # missed them and four loop devices ended up attached to the same userdata image - the
    # kernel then read the image through several mappings, ext4 threw I/O errors and the
    # guest's processes died with them ("zygote_exec: I/O error").
    for d in "$STAGE/images/" "$STAGE/userdata/" "$STAGE/apex_cache/" "$STAGE/apex_map/" "$STAGE/system.raw" "$STAGE/userdata.img"; do
        detach_loops_for "$d"
    done
}

detach_loops_for() {
    # busybox "losetup -a" truncates long backing paths, so match on the kernel's own record.
    for b in /sys/block/loop*/loop/backing_file; do
        [ -f "$b" ] || continue
        case "$(cat "$b" 2>/dev/null)" in
            *"$1"*) $BB losetup -d "/dev/block/$(basename "$(dirname "$(dirname "$b")")")" 2>/dev/null || true ;;
        esac
    done
}

# Put the host's Android version properties back from the HOST's own build.prop files. The
# session swaps them for the guest's (gsi_switch.sh) and used to restore them from a saved copy;
# when a previous session had not been returned the saved copy held the guest's values and the
# host framework then crashed on "sdkVersionFull and sdkVersion don't match". Idempotent.
restore_host_props() {
    for f in /system/build.prop /product/etc/build.prop /system_ext/etc/build.prop; do
        [ -f "$f" ] || continue
        grep -E '^ro\.([a-z_]+\.)?build\.version\.(sdk|release|release_or_codename|release_or_preview_display|codename|preview_sdk)=' "$f" | \
        while IFS== read -r k v; do
            [ -n "$k" ] && "$RP" -n "$k" "$v" 2>/dev/null
        done
    done
    hs=$(sed -n 's/^ro.build.version.sdk=//p' /system/build.prop 2>/dev/null)
    [ -n "$hs" ] && "$RP" -n ro.build.version.sdk_full "$hs.0" 2>/dev/null
    # ABI / zygote properties a 64-bit-only guest overrides on a 64+32 bit host (gsi_switch.sh records the host's values).
    if [ -f "$STAGE/abi_prev" ]; then
        while IFS== read -r k v; do
            [ -n "$k" ] && "$RP" -n "$k" "$v" 2>/dev/null
        done < "$STAGE/abi_prev"
    fi
}
