#!/system/bin/sh
# Builds the guest's mount tree: system image (ro), its own userdata image (rw),
# APEX payloads, host vendor bind-mounts and the overlays you uploaded.
# Nothing here touches a real partition; a reboot discards every mount.
. /data/local/tmp/gsiboot/common.sh
log() { echo "[prepare] $*"; }
fail() { echo "[prepare] FATAL: $*"; exit 1; }

[ -f "$SYSTEM_IMG" ] || fail "no system image imported"
[ -f "$USERDATA_IMG" ] || fail "no userdata image created"

log "0. refuse to build on leftovers from an earlier attempt"
# Unmounting while the host OS is fully up rebooted the phone (three times), so do not
# try to clean up here. Leftover mounts only exist after a failed revert; a reboot
# always clears them.
if is_mounted "$ROOTFS" || is_mounted "$DATA" || is_mounted "$STAGE/ovl"; then
    fail "mounts from an earlier attempt are still active; reboot the phone, then try again"
fi

# [safety 2026-10-25] The host's package database is the one file a session must not leave
# changed. While /data/app is bridged into the guest image, a host PackageManagerService that
# starts anyway (init resurrects zygote) sees the host's installed packages with no code and
# reconciles them away; the next host boot then deletes their real APKs from /data/app. That
# is the data loss of 2026-10-24/25 on both phones. So: keep a copy of the package database,
# and if a previous session ended without a clean return (the marker is still there), put the
# copy back before anything is mounted.
if [ -f "$STAGE/session_open" ] && [ -f "$STAGE/host_packages_backup.xml" ]; then
    # Only if packages are actually MISSING. Restoring blindly also undid legitimate changes
    # made after the copy was taken - installing the GsiBoot app from the phone dropped out of
    # the host's package list that way when an earlier session never returned.
    cur=$(grep -c '<package ' /data/system/packages.xml 2>/dev/null)
    bak=$(grep -c '<package ' "$STAGE/host_packages_backup.xml" 2>/dev/null)
    if [ "${cur:-0}" -lt "${bak:-0}" ]; then
        log "0b. package database lost entries ($cur < $bak); restoring the pre-session copy"
        cp -f "$STAGE/host_packages_backup.xml" /data/system/packages.xml && \
            log "   /data/system/packages.xml restored from the pre-session copy" || \
            log "   WARNING: could not restore /data/system/packages.xml"
        chown system:system /data/system/packages.xml 2>/dev/null
        chmod 644 /data/system/packages.xml 2>/dev/null
    else
        log "0b. package database intact ($cur packages, copy has $bak); left alone"
    fi
fi
rm -f "$STAGE/session_open"
ls -1 /data/app 2>/dev/null | $BB sort > "$STAGE/host_appdirs_before"
if [ -f /data/system/packages.xml ]; then
    cp -f /data/system/packages.xml "$STAGE/host_packages_backup.xml" 2>/dev/null
    md5sum /data/system/packages.xml 2>/dev/null | cut -d' ' -f1 > "$STAGE/host_packages.md5"
fi
# ORDER MATTERS: mask first, kill second. Killing first leaves a window in which init respawns the real zygote
# (it did within half a second, ten times in a row, and the boot was refused with "the host framework is still
# running"); with the stand-in already in place the respawned "zygote" is a sleeping shell script.
# [safety 2026-10-25] init brings the host framework back after ctl.stop (zygote is a critical
# service), and a host system_server that runs while /data/app points into the guest image is
# what rewrote the host package database (and, on the Redmi Note 14, rebooted the phone with
# "Received sys.powerctl='reboot,Rollback staged install'). Mask the binary init would exec
# with a stand-in that just sleeps: init sees a service that is running, so it neither restarts
# it nor counts a crash. These are bind mounts, so a reboot always clears them.
mkdir -p "$STAGE/mask"
printf '#!/system/bin/sh\n# gsiboot: the host framework stays down while the guest runs\nwhile true; do sleep 3600; done\n' \
    > "$STAGE/mask/app_process"
chmod 755 "$STAGE/mask/app_process"
for b in /system/bin/app_process64 /system/bin/app_process32 /system/bin/app_process; do
    [ -e "$b" ] || continue
    is_mounted "$b" || $BB mount --bind "$STAGE/mask/app_process" "$b" 2>/dev/null
    if is_mounted "$b"; then log "host framework masked: $b"; else log "WARNING: could not mask $b"; fi
done
# Nothing may be bridged while the host framework can run: kill any host zygote/system_server
# that survived the switch and wait until they are gone.
# Only the framework itself counts: Java command-line tools (am, settings, svc, monkey...) also run as
# "app_process64" for a moment, and matching those made this check fail whenever anything (an adb session, a
# watcher) ran one while the boot started - the framework was gone, the boot was refused anyway.
for i in 1 2 3 4 5 6 7 8 9 10; do
    hp=$(pidof zygote64 zygote system_server 2>/dev/null)
    [ -z "$hp" ] && break
    kill -9 $hp 2>/dev/null
    sleep 0.5
done
[ -z "$(pidof zygote64 system_server 2>/dev/null)" ] || fail "the host framework is still running; refusing to bridge host app data"

: > "$STAGE/session_open"

log "1. loop device nodes"
ensure_loop_nodes
# Nothing of ours is mounted at this point (step 0), so any loop still backed by our files is a leftover.
detach_loops_for "$STAGE/apex_cache/"

log "2. system image -> $ROOTFS (read-only)"
mkdir -p "$ROOTFS"
if is_mounted "$ROOTFS" && [ ! -f "$ROOTFS/system/bin/sh" ]; then
    $BB umount -l "$ROOTFS" 2>/dev/null
fi
if ! is_mounted "$ROOTFS"; then
    detach_loops_for system.raw
    detach_loops_for "$STAGE/images/"
    L=$(attach_loop "$SYSTEM_IMG") || fail "cannot attach system image"
    # GSIs ship either ext4 or EROFS (newer images use EROFS for system).
    # Read-only, and never let an ext4 error in an image we did not build panic the kernel.
    fst=$(fs_type_of "$SYSTEM_IMG")
    if [ "$fst" = erofs ]; then fopt=ro; else fopt=ro,errors=continue; fi
    $BB mount -t "$fst" -o "$fopt" "$L" "$ROOTFS" || fail "system image is not mountable $fst"
fi
# GSIs are either system-as-root (system/ below /) or a bare system tree.
if [ ! -f "$ROOTFS/system/bin/sh" ]; then
    fail "image has no /system/bin/sh (not a system-as-root GSI?)"
fi

log "2b. binder_ndk compatibility (older GSI on a newer vendor)"
# Vendor AIDL NDK libs built for Android 16+ import
# AIBinder_Class_setTransactionCodeToFunctionNameMap; an Android 15
# libbinder_ndk.so lacks it, which makes the Adreno EGL driver fail to dlopen.
# Overlay /system/lib64 (tmpfs upper layer, image untouched) with a shim named
# libbinder_ndk.so that provides the symbol and depends on the original, renamed.
BN="$ROOTFS/system/lib64/libbinder_ndk.so"
OVL="$STAGE/ovl"
if is_mounted "$ROOTFS/system/lib64"; then
    log "lib64 overlay already in place"
elif [ "$BINDER_LIBS" = host ] && [ -f "$BN" ]; then
    # The host's servicemanager (newer than the image) answers the image's old
    # libbinder with empty/unusable replies: every service lookup fails. Use the
    # host's binder stack inside the guest. libbinder needs the host's
    # libapexsupport (AApexSupport_loadLibrary) and a libc++ that has
    # std::__hash_memory, so those come along. Tmpfs overlay: the image is untouched.
    $BB umount -l "$OVL" 2>/dev/null
    mkdir -p "$OVL" && $BB mount -t tmpfs tmpfs "$OVL" && mkdir -p "$OVL/up" "$OVL/work"
    ok=1
    for lib in libbinder.so libbinder_ndk.so libapexsupport.so libc++.so; do
        if cp "/system/lib64/$lib" "$OVL/up/$lib"; then
            chmod 644 "$OVL/up/$lib"
            $BB chcon u:object_r:system_lib_file:s0 "$OVL/up/$lib" 2>/dev/null
            log "  host $lib"
        else
            log "WARNING: cannot copy host $lib"; ok=0
        fi
    done
    # LD_PRELOAD bridge for Parcel::compareData (renamed between the two releases).
    if [ -f "$STAGE/libgsiboot_compat.so" ]; then
        cp "$STAGE/libgsiboot_compat.so" "$OVL/up/libgsiboot_compat.so"
        chmod 644 "$OVL/up/libgsiboot_compat.so"
        $BB chcon u:object_r:system_lib_file:s0 "$OVL/up/libgsiboot_compat.so" 2>/dev/null
    else
        log "WARNING: libgsiboot_compat.so missing (run step 1 in the app)"; ok=0
    fi
    if [ "$ok" = 1 ] && $BB mount -t overlay overlay \
        -o "lowerdir=$ROOTFS/system/lib64,upperdir=$OVL/up,workdir=$OVL/work" "$ROOTFS/system/lib64"; then
        log "installed the host's binder stack"
    else
        log "WARNING: host binder stack not installed; the guest will not find services"
    fi
elif [ "$BINDER_LIBS" = none ]; then
    log "BINDER_LIBS=none; image libs left alone"
    # Only the LD_PRELOAD shim goes in (tmpfs overlay over the image's lib64): its per-fix
    # switches (restorecon tolerance, ...) are what keeps installd and system_server alive.
    if [ -f "$STAGE/libgsiboot_compat.so" ]; then
        $BB umount -l "$OVL" 2>/dev/null
        mkdir -p "$OVL" && $BB mount -t tmpfs tmpfs "$OVL" && mkdir -p "$OVL/up" "$OVL/work"
        cp "$STAGE/libgsiboot_compat.so" "$OVL/up/libgsiboot_compat.so"
        chmod 644 "$OVL/up/libgsiboot_compat.so"
        $BB chcon u:object_r:system_lib_file:s0 "$OVL/up/libgsiboot_compat.so" 2>/dev/null
        if $BB mount -t overlay overlay             -o "lowerdir=$ROOTFS/system/lib64,upperdir=$OVL/up,workdir=$OVL/work" "$ROOTFS/system/lib64"; then
            log "installed the compat shim only"
        else
            log "WARNING: could not overlay the compat shim"
        fi
    fi
elif [ -f "$BN" ] && ! grep -q AIBinder_Class_setTransactionCodeToFunctionNameMap "$BN"; then
    if [ -x "$STAGE/renamesoname" ] && [ -f "$STAGE/libbinder_ndk_shim.so" ]; then
        $BB umount -l "$OVL" 2>/dev/null
        mkdir -p "$OVL" && $BB mount -t tmpfs tmpfs "$OVL" && mkdir -p "$OVL/up" "$OVL/work"
        if "$STAGE/renamesoname" "$BN" "$OVL/up/libbinder_ndr.so" libbinder_ndk.so libbinder_ndr.so; then
            cp "$STAGE/libbinder_ndk_shim.so" "$OVL/up/libbinder_ndk.so"
            chmod 644 "$OVL/up/libbinder_ndr.so" "$OVL/up/libbinder_ndk.so"
            $BB chcon u:object_r:system_lib_file:s0 "$OVL/up/libbinder_ndr.so" "$OVL/up/libbinder_ndk.so" 2>/dev/null
            if $BB mount -t overlay overlay \
                -o "lowerdir=$ROOTFS/system/lib64,upperdir=$OVL/up,workdir=$OVL/work" "$ROOTFS/system/lib64"; then
                log "installed libbinder_ndk shim"
            else
                log "WARNING: overlay mount failed; the Adreno driver will not load"
            fi
        else
            log "WARNING: could not rename libbinder_ndk soname"
        fi
    else
        log "WARNING: renamesoname/shim missing (run step 1 in the app)"
    fi
else
    log "image's libbinder_ndk already has the symbol; no shim needed"
fi

log "3. userdata image -> $DATA (read-write, private to the guest)"
mkdir -p "$DATA"
if ! is_mounted "$DATA"; then
    detach_loops_for userdata.img
    detach_loops_for "$STAGE/userdata/"
    # Android's mke2fs.conf formats with "errors = panic": one filesystem error in this
    # image (easy to get after a hard reset while it was mounted) makes the KERNEL
    # PANIC on the next write, which is what rebooted the phone over and over. Repair
    # it, switch its error policy to remount-ro, and override the policy at mount time.
    if command -v e2fsck >/dev/null 2>&1; then
        e2fsck -fy "$USERDATA_IMG" > "$STAGE/e2fsck.log" 2>&1
        log "e2fsck exit $? (see e2fsck.log)"
    fi
    command -v tune2fs >/dev/null 2>&1 && tune2fs -e remount-ro "$USERDATA_IMG" >/dev/null 2>&1
    L=$(attach_loop "$USERDATA_IMG") || fail "cannot attach userdata image"
    $BB mount -t ext4 -o rw,noatime,errors=remount-ro "$L" "$DATA" || fail "userdata image is not mountable (recreate it in the app)"
fi

mkdir -p "$ROOTFS/dev" "$ROOTFS/proc" "$ROOTFS/sys" "$ROOTFS/linkerconfig" "$ROOTFS/vendor" \
    "$ROOTFS/odm" "$ROOTFS/vendor_dlkm" "$ROOTFS/mnt" "$ROOTFS/storage" "$ROOTFS/apex" \
    "$ROOTFS/data" "$ROOTFS/postinstall" 2>/dev/null

log "4. core mounts"
is_mounted "$ROOTFS/proc" || $BB mount -t proc proc "$ROOTFS/proc"
# A fresh sysfs has an empty /sys/fs/cgroup, and zygote then aborts forking
# system_server with "createProcessGroup failed, kernel missing CONFIG_CGROUP_CPUACCT?".
# Bind just the host's cgroup v2 mount on top (rbind'ing all of /sys made the guest
# script die right after pivot).
is_mounted "$ROOTFS/sys" || $BB mount -t sysfs sysfs "$ROOTFS/sys"
if is_mounted /sys/fs/cgroup && ! is_mounted "$ROOTFS/sys/fs/cgroup"; then
    $BB mount --bind /sys/fs/cgroup "$ROOTFS/sys/fs/cgroup" && $BB mount --make-private "$ROOTFS/sys/fs/cgroup"
fi
# The guest's connectivity JNI (ClatCoordinator) verifies the clat BPF program
# under /sys/fs/bpf/net_shared in JNI_OnLoad and aborts system_server when it is
# missing ("jniClatCoordinator: bpf_obj_get ... prog_clatd... failed"). Only the
# host has loaded that program, and a fresh sysfs has neither the program nor
# the fs_bpf SELinux label, so bind the host's /sys/fs/bpf like the cgroup tree.
if is_mounted /sys/fs/bpf && ! is_mounted "$ROOTFS/sys/fs/bpf"; then
    $BB mount --bind /sys/fs/bpf "$ROOTFS/sys/fs/bpf" && $BB mount --make-private "$ROOTFS/sys/fs/bpf"
fi
# [overlay: bpf_perm_map] An image whose connectivity module still opens the old per-uid permission
# map (map_netd_uid_permission_map) on a host that only has the chunked one: NetworkStats then
# throws "Cannot open uid permission map" and system_server dies. Pin an empty stand-in; the
# kernel programs keep using the host's own map. Removed again on return.
if ov_on bpf_perm_map && [ -x "$STAGE/bpfpin" ] && [ -f "$STAGE/bpf_maps.txt" ]; then
    n=0
    while read -r name k v extra; do
        case "$name" in ''|'#'*) continue ;; esac
        PM=/sys/fs/bpf/netd_shared/map_netd_$name
        [ -e "$PM" ] && continue
        if [ "$extra" = ringbuf ]; then out=$("$STAGE/bpfpin" "$PM" 0 0 65536 ringbuf 2>&1)
        else out=$("$STAGE/bpfpin" "$PM" "$k" "$v" 4000 2>&1); fi
        case "$out" in
            pinned*) echo "$PM" >> "$STAGE/bpf_pinned"; chmod 0666 "$PM"; $BB chown 1000:3006 "$PM"; n=$((n + 1)) ;;
            *) log "bpf stand-in $name: $out" ;;
        esac
    done < "$STAGE/bpf_maps.txt"
    log "bpf stand-in maps pinned: $n"
fi
if [ ! -e /dev/binderfs/binder ]; then
    mount -t binder binder /dev/binderfs 2>/dev/null
    chmod 666 /dev/binderfs/binder /dev/binderfs/hwbinder /dev/binderfs/vndbinder 2>/dev/null
fi
$BB mount --make-rprivate "$ROOTFS" 2>/dev/null
if ! is_mounted "$ROOTFS/dev"; then
    $BB mount --rbind /dev "$ROOTFS/dev" && $BB mount --make-rprivate "$ROOTFS/dev"
fi
for d in linkerconfig; do
    is_mounted "$ROOTFS/$d" || $BB mount --rbind /$d "$ROOTFS/$d"
done
# The vendor side is the host's: this is why a GSI can run without flashing.
for d in vendor odm vendor_dlkm; do
    [ -d /$d ] && { is_mounted "$ROOTFS/$d" || $BB mount --bind /$d "$ROOTFS/$d"; }
done
# Samsung's audio effects in the guest's /system are 2024 Galaxy A15 builds that read
# tuning files from the host's /vendor/etc, which are in the S26's newer formats.
# SoundBooster logs "Param mismatch", SAG_EQ's parser segfaults in strtok_r on
# SoundBoosterParam.txt, and Dolby's ProfileParamArray overflows its stack on
# dolby/dax-default.xml; either takes the guest audioserver down before it registers
# media.audio_policy. Hide those files from the guest (overlay whiteouts over a tmpfs) so
# the effects fall back to their built-in parameters. The host's files are untouched.
VETC="$STAGE/vetc"
HIDE_VENDOR_ETC="SoundBoosterParam.txt dolby/dax-default.xml"
# [overlay: audio]
if ov_on audio && [ -d "$ROOTFS/vendor/etc" ] && ! is_mounted "$VETC"; then
    mkdir -p "$VETC" && $BB mount -t tmpfs tmpfs "$VETC" && mkdir -p "$VETC/up" "$VETC/work"
    for f in $HIDE_VENDOR_ETC; do
        [ -e "$ROOTFS/vendor/etc/$f" ] || continue
        mkdir -p "$VETC/up/$(dirname "$f")" && mknod "$VETC/up/$f" c 0 0
    done
    if $BB mount -t overlay overlay -o "lowerdir=$ROOTFS/vendor/etc,upperdir=$VETC/up,workdir=$VETC/work" "$ROOTFS/vendor/etc"; then
        log "hid from the guest: $HIDE_VENDOR_ETC"
    else
        log "WARNING: could not hide the vendor audio tuning files; the guest audioserver may crash"
    fi
fi
# The host's vold.fstab lists volumes whose fstrim the guest's Android 15 vold
# crashes on (SIGSEGV on a null String16 inside PersistableBundle::putString in
# Trim), and a dead vold makes system_server shut the guest down. The guest has
# no public volumes of its own, so hand vold an empty fstab: Trim iterates
# nothing, and SSS's reconnect loop stays quiet.
if [ -f "$ROOTFS/vendor/etc/vold.fstab" ]; then
    : > "$STAGE/empty_vold.fstab"
    $BB mount --bind "$STAGE/empty_vold.fstab" "$ROOTFS/vendor/etc/vold.fstab" 2>/dev/null \
        && $BB mount --make-private "$ROOTFS/vendor/etc/vold.fstab" 2>/dev/null
fi
# The guest's /mnt must be WRITABLE: StorageManagerService creates /mnt/user/0 while
# starting, and a read-only parent aborts system_server outright
# ("fs_prepare_dir failed on /mnt/user/0: Read-only file system"). This phone's host /mnt is
# a read-only tmpfs, so a plain --rbind of it (what this used to do) hands the guest a
# read-only /mnt and the boot dies there. Instead: a fresh writable tmpfs as the guest's /mnt,
# with the host's own /mnt subtrees (vendor, product, ...) bound back in read-only, since the
# guest's HALs look for them.
if ! is_mounted "$ROOTFS/mnt"; then
    $BB mount -t tmpfs tmpfs "$ROOTFS/mnt" 2>/dev/null || $BB mount --rbind /mnt "$ROOTFS/mnt"
fi
if [ "$(stat -f -c %T "$ROOTFS/mnt" 2>/dev/null)" = tmpfs ]; then
    mkdir -p "$STAGE/mnthold"
    is_mounted "$STAGE/mnthold" || $BB mount -t tmpfs tmpfs "$STAGE/mnthold" 2>/dev/null
    for d in vendor product system_ext vendor_dlkm odm; do
        [ -d "/mnt/$d" ] || continue
        mkdir -p "$STAGE/mnthold/$d" 2>/dev/null
        is_mounted "$STAGE/mnthold/$d" || $BB mount --rbind "/mnt/$d" "$STAGE/mnthold/$d" 2>/dev/null
        mkdir -p "$ROOTFS/mnt/$d" 2>/dev/null
        is_mounted "$ROOTFS/mnt/$d" || $BB mount --rbind "$STAGE/mnthold/$d" "$ROOTFS/mnt/$d" 2>/dev/null
    done
fi
# The copies of the host's /mnt mounts share propagation with the originals: unmounting them
# on return (cleanup_mounts) unmounted the host's own /mnt/installer, /mnt/androidwritable and
# so on too, which left every host app aborting at start ("Failed to mount /mnt/installer/0
# to /storage") until a reboot. Make them private so the guest can never touch the host's.
$BB mount --make-rprivate "$ROOTFS/mnt" 2>/dev/null
# The host's /system_ext/apex used to be bind-mounted here so paths reported by
# the host's apexd resolved inside the guest. apexfake now serves the guest's own
# apex list, and the host's containers are Android 17: the guest's A15
# PackageManagerService refuses to parse them ("Requires newer sdk version #37").
# Keep the directory (the image's own files, or an empty one) instead.
mkdir -p "$ROOTFS/system_ext/apex"

# [overlay: anim_highend] Launcher animation level. Samsung reads it from
# floating_feature.xml (SEC_FLOATING_FEATURE_LAUNCHER_CONFIG_ANIMATION_TYPE: LowEnd/HighEnd).
# The image is read-only, so a patched copy is generated from the image's own file and
# bind-mounted over it inside the guest. Uploaded file overlays (next step) override it.
if ov_on anim_highend && [ -f "$ROOTFS/system/etc/floating_feature.xml" ]; then
    mkdir -p "$STAGE/gen"
    FFK=SEC_FLOATING_FEATURE_LAUNCHER_CONFIG_ANIMATION_TYPE
    FFS="$ROOTFS/system/etc/floating_feature.xml"
    if grep -q "<$FFK>" "$FFS"; then
        sed "s#<$FFK>[^<]*<#<$FFK>HighEnd<#" "$FFS" > "$STAGE/gen/floating_feature.xml"
    else
        # The key is missing from this image: add it before the closing tag.
        $BB sed "/<\/SecFloatingFeatureSet>/i <$FFK>HighEnd</$FFK>" "$FFS" > "$STAGE/gen/floating_feature.xml"
    fi
    chmod 644 "$STAGE/gen/floating_feature.xml"
    $BB umount -l "$FFS" 2>/dev/null
    if $BB mount --bind "$STAGE/gen/floating_feature.xml" "$FFS"; then
        log "launcher animations: HighEnd"
    else
        log "WARNING: could not apply the HighEnd animation overlay"
    fi
fi

log "5. uploaded overlays"
# overlays.txt lines: <file in $STAGE/overlays>|<absolute path inside the guest>
if [ -f "$STAGE/overlays.txt" ]; then
    while IFS='|' read -r f target; do
        [ -n "$f" ] && [ -n "$target" ] && [ -f "$STAGE/overlays/$f" ] || continue
        [ -e "$ROOTFS$target" ] || { log "skip $f: $target not in image"; continue; }
        chmod 644 "$STAGE/overlays/$f"
        $BB umount -l "$ROOTFS$target" 2>/dev/null
        $BB mount --bind "$STAGE/overlays/$f" "$ROOTFS$target" && log "overlay $f -> $target"
    done < "$STAGE/overlays.txt"
fi

log "6. guest /data skeleton"
# $DATA/user/0 must exist before the guest starts (gsi_inner.sh bind-mounts /data/data over it): on a freshly
# formatted userdata nothing else has created it yet, the bind was skipped, and every app looked for its private
# data in an empty folder ("unable to open database file" in every provider, Settings, Contacts, Media...).
mkdir -p "$DATA/adb" "$DATA/apex" "$DATA/dalvik-cache/arm64" "$DATA/local/tmp" \
    "$DATA/user/0" "$DATA/user_de/0""$DATA/system/users/0" "$DATA/system_de/0/spblob" \
    "$DATA/system_ce/0" "$DATA/misc/user/0" "$DATA/misc_de/0" "$DATA/misc_ce/0" \
    "$DATA/misc/bluedroid" "$DATA/misc/bluetooth" "$DATA/misc/profiles/cur/0" \
    "$DATA/misc/profiles/ref/0" "$DATA/anr" "$DATA/app" "$DATA/app-staging" \
    "$DATA/rollback" "$DATA/incremental" "$DATA/resource-cache" "$DATA/data" \
    "$DATA/media/0" "$DATA/misc/adb" 2>/dev/null
# Directories an Android init creates in post-fs-data (the guest never runs it) that system_server needs at once: Android 16's
# GraphicsStatsService throws "Graphics stats directory does not exist: /data/system/graphicsstats" and takes system_server down on
# a freshly formatted userdata (the app-created one did exactly that), DropBox cannot list /data/system/dropbox.
mkdir -p "$DATA/system/graphicsstats" "$DATA/system/dropbox" "$DATA/system/heapdump" 2>/dev/null
$BB chown 1000:1000 "$DATA/system" "$DATA/system/graphicsstats" "$DATA/system/dropbox" "$DATA/system/heapdump" 2>/dev/null
chmod 0771 "$DATA/system/graphicsstats" 2>/dev/null
chmod 0700 "$DATA/system/dropbox" "$DATA/system/heapdump" 2>/dev/null
# Samsung's vold prepares /data/vendor_ce/<user>.new and /data/vendor_de/<user>.new when it prepares a user's
# storage. On a freshly formatted userdata their parents do not exist, the prepare fails, vold then "destroys" the
# user's storage (including system_de/<user>/spblob) and user 0 never unlocks. Harmless for any other image, so it
# is part of the always-on skeleton, not of an overlay.
mkdir -p "$DATA/vendor_ce/0" "$DATA/vendor_de/0/fpdata" 2>/dev/null
$BB chown 1000:1000 "$DATA/vendor_ce" "$DATA/vendor_ce/0" "$DATA/vendor_de" "$DATA/vendor_de/0" "$DATA/vendor_de/0/fpdata" 2>/dev/null
chmod 0771 "$DATA/vendor_ce" "$DATA/vendor_ce/0" "$DATA/vendor_de" "$DATA/vendor_de/0" 2>/dev/null
chmod 0770 "$DATA/vendor_de/0/fpdata" 2>/dev/null
chmod 0755 "$DATA/media" "$DATA/media/0" 2>/dev/null
# [overlay: lock_repair] A first boot that died while LockSettings was creating the synthetic password
# leaves locksettings.db claiming one exists while spblob/ is empty; from then on every unlock fails
# ("Failed to unwrap synthetic password for unsecured user 0") and user 0 stays locked, so only a few
# apps can start. With no blob there is no credential to lose: drop the stale database.
if ov_on lock_repair; then
    if [ -f "$DATA/system/locksettings.db" ] && [ -z "$(ls -A "$DATA/system_de/0/spblob" 2>/dev/null)" ]; then
        rm -f "$DATA"/system/locksettings.db "$DATA"/system/locksettings.db-* "$DATA"/system/locksettings.db.bak
        log "lock_repair: removed a locksettings.db without credential blobs"
    fi
fi
# [overlay: lock_repair, continued] Samsung's LockSettings (One UI 9) writes a new protector's
# files only to /data/sec_backup_de/<user>/spblob but reads them from /data/system_de/<user>/spblob,
# so the first boot creates the credential and every later unlock fails with "secdiscardable file
# not found" (LockSettings caches that miss, so it has to be fixed before system_server starts).
# Mirror the files into the folder it reads, in both directions.
if ov_on lock_repair; then
    for sb in "$DATA/gsiboot_spblob_keep:$DATA/sec_backup_de/0/spblob" "$DATA/sec_backup_de/0/spblob:$DATA/system_de/0/spblob" "$DATA/system_de/0/spblob:$DATA/sec_backup_de/0/spblob"; do
        src="${sb%%:*}"; dst="${sb##*:}"
        [ -n "$(ls -A "$src" 2>/dev/null)" ] || continue
        mkdir -p "$dst" 2>/dev/null
        for f in "$src"/*; do [ -e "$dst/${f##*/}" ] || cp -p "$f" "$dst/" 2>/dev/null; done
        $BB chown -R 1000:1000 "$dst" 2>/dev/null
        chmod 0700 "$dst" 2>/dev/null; chmod 0600 "$dst"/* 2>/dev/null
        log "lock_repair: mirrored synthetic-password files $src -> $dst"
    done
fi
# One-shot: a guest whose locksettings.db points at a synthetic password it cannot read
# ("secdiscardable file not found") never unlocks user 0. `touch $STAGE/reset_lock` drops the
# guest's lock data (guest image only) so the next boot creates a fresh, unsecured credential.
if [ -f "$STAGE/reset_lock" ]; then
    rm -f "$DATA"/system/locksettings.db "$DATA"/system/locksettings.db-* "$DATA"/system/locksettings.db.bak
    rm -rf "$DATA/system_de/0/spblob" "$DATA/sec_backup_de/0/spblob"
    rm -f "$STAGE/reset_lock"
    log "reset_lock: guest lock data removed"
fi
# [overlay: fingerprint_dir] ColorOS' fingerprint service retries "mkdir /data/vendor_de/0/fpdata" in a tight
# loop when /data/vendor_de/0 does not exist (it is normally made by init), pinning a CPU core and
# flooding the log until the whole phone crawls. Create the folders; the host's sensor stays unused.
if ov_on fingerprint_dir; then
    mkdir -p "$DATA/vendor_de/0/fpdata" "$DATA/vendor_ce/0" 2>/dev/null
    $BB chown 1000:1000 "$DATA/vendor_de" "$DATA/vendor_de/0" "$DATA/vendor_de/0/fpdata" "$DATA/vendor_ce" "$DATA/vendor_ce/0" 2>/dev/null
    chmod 0771 "$DATA/vendor_de" "$DATA/vendor_de/0" "$DATA/vendor_ce" "$DATA/vendor_ce/0" 2>/dev/null
    chmod 0770 "$DATA/vendor_de/0/fpdata" 2>/dev/null
fi
# [overlay: settings_de_dir] ColorOS' package manager does not create the device-protected data
# dir of the settings provider (runs as system inside system_server) before the provider opens its
# database there, and system_server dies with SQLITE_CANTOPEN. Make the dir ourselves.
if ov_on settings_de_dir; then
    mkdir -p "$DATA/user_de/0/com.android.providers.settings" 2>/dev/null
    $BB chown 1000:1000 "$DATA/user_de/0/com.android.providers.settings" 2>/dev/null
    chmod 0700 "$DATA/user_de/0/com.android.providers.settings" 2>/dev/null
fi
# Created by mkdir above as root; LockSettings (uid system) must be able to write its credential blobs here.
$BB chown system:system "$DATA/system_de/0/spblob" 2>/dev/null
chmod 0700 "$DATA/system_de/0/spblob" 2>/dev/null
$BB chown system:system "$DATA" "$DATA/app" "$DATA/app-staging" "$DATA/anr" "$DATA/dalvik-cache" \
    "$DATA/incremental" "$DATA/resource-cache" "$DATA/rollback" "$DATA/system" 2>/dev/null
$BB chmod 0771 "$DATA" "$DATA/app" "$DATA/app-staging" "$DATA/anr" "$DATA/dalvik-cache" \
    "$DATA/incremental" "$DATA/resource-cache" "$DATA/rollback" "$DATA/system" 2>/dev/null
# Only these top-level directories, never their contents: a recursive chown here re-owned
# every app's /data/user_de/0/<pkg> (and everything under misc) to system on each boot,
# installd then failed to prepare them ("Expected path ... with owner 10054:10054 but
# found 1000:1000") and PackageManager wiped and recreated the data of all apps, so the
# launcher layout and every app's settings reset on each boot. -h: never follow symlinks
# ($DATA/user/0 is an absolute symlink to /data/data, from here the HOST's app data).
$BB chown -h system:system "$DATA/system" "$DATA/system_de" "$DATA/system_ce" "$DATA/user" \
    "$DATA/user_de" "$DATA/user_de/0" "$DATA/misc" "$DATA/misc_de" "$DATA/misc_ce" \
    "$DATA/system/users" "$DATA/system/users/0" "$DATA/system_de/0" "$DATA/system_ce/0" \
    "$DATA/misc/user" "$DATA/misc/user/0" "$DATA/misc_de/0" "$DATA/misc_ce/0" 2>/dev/null
$BB chown 1002:1002 "$DATA/misc/bluedroid" "$DATA/misc/bluetooth" 2>/dev/null
$BB chmod 0770 "$DATA/misc/bluedroid" "$DATA/misc/bluetooth" 2>/dev/null
# First boot of a fresh image: adb must stay enabled or the guest drops the USB
# gadget and you lose your only way back in.
GSET="$DATA/system/users/0/settings_global.xml"
if [ -f "$GSET" ]; then
    grep -q 'name="adb_enabled"' "$GSET" || \
        sed -i 's#</settings>#    <setting id="adb_enabled" name="adb_enabled" value="1" package="android" />\n</settings>#' "$GSET"
fi
[ -f /data/misc/adb/adb_keys ] && cp -f /data/misc/adb/adb_keys "$DATA/misc/adb/adb_keys" && chmod 640 "$DATA/misc/adb/adb_keys"

# The staged tree is created as shell_data_file; the guest's system_server cannot
# touch that label, so relabel it as a real /data would be.
for d in system system_de system_ce user user_de misc misc_de misc_ce anr dalvik-cache \
         local resource-cache app app-staging rollback incremental; do
    [ -e "$DATA/$d" ] && $BB chcon -R u:object_r:system_data_file:s0 "$DATA/$d" 2>/dev/null
done
$BB chcon u:object_r:system_data_file:s0 "$DATA" 2>/dev/null

# [overlay: preinstall_apps] Apps this GSI lacks but the user wants built in: Google Play services (the phone's
# own GmsCore.apk) and Samsung Gallery. They are staged under $STAGE/preinstall/ (see README):
#   product_priv-app/<Name>/<Name>.apk   -> overlaid onto /system/product/priv-app (system, privileged)
#   priv-app/<Name>/<Name>.apk           -> overlaid onto /system/priv-app (system, privileged)
# Here they are only copied into the guest's data as the overlay upper layers; gsi_inner.sh mounts the overlays
# before system_server scans the apps. Nothing is written to the system image or to the host.
if ov_on preinstall_apps && [ -d "$STAGE/preinstall" ]; then
    for part in product_priv-app priv-app; do
        src="$STAGE/preinstall/$part"
        [ -d "$src" ] || continue
        mkdir -p "$DATA/preinstall_up/$part" "$DATA/preinstall_wk/$part"
        for apk in "$src"/*/*.apk; do
            [ -f "$apk" ] || continue
            name=${apk%/*}; name=${name##*/}
            dst="$DATA/preinstall_up/$part/$name"
            mkdir -p "$dst"
            if [ "$(stat -c %s "$apk")" != "$(stat -c %s "$dst/${apk##*/}" 2>/dev/null)" ]; then
                cp -f "$apk" "$dst/${apk##*/}" && log "preinstall_apps: $part/$name staged"
            fi
        done
    done
    chmod -R a+rX "$DATA/preinstall_up" 2>/dev/null
    $BB chcon -R u:object_r:system_file:s0 "$DATA/preinstall_up" 2>/dev/null
fi

# Host apps (Boot page -> Host apps): APKs the user picked from the host are copied into
# the guest's data as <pkg>/<apk> so gsi_switch.sh can install them with pm once the guest
# package manager answers. Nothing is overlaid into the system image.
if [ -s "$STAGE/hostapps.txt" ] && [ -d "$STAGE/hostapps" ]; then
    rm -rf "$DATA/hostapps"
    mkdir -p "$DATA/hostapps"
    cp -rf "$STAGE/hostapps"/. "$DATA/hostapps"/ 2>/dev/null
    cp -f "$STAGE/hostapps.txt" "$DATA/hostapps.txt" 2>/dev/null
    chmod -R a+rX "$DATA/hostapps" 2>/dev/null
    log "host_apps: staged $(ls "$DATA/hostapps" 2>/dev/null | wc -l) app package(s) for installation"
fi

# [overlay: nfc] Samsung's NFC service compares the stored "os_ver" preference with the guest's
# Android version. It was never stored (the service crashes before saving), so every start
# forced a chip firmware download that fails on the host-owned chip, and the service aborted
# ("Watchdog triggered, aborting"). Store the version so no download is forced.
if ov_on nfc; then
    NFCD="$DATA/user_de/0/com.android.nfc"
    mkdir -p "$NFCD/shared_prefs" 2>/dev/null
    NFCP="$NFCD/shared_prefs/SamsungNfcPrefs.xml"
    if [ ! -f "$NFCP" ]; then
        printf "%s\n" "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>" "<map>" \
            '    <boolean name="fw_download_onprogress" value="false" />' '    <string name="os_ver">15</string>' "</map>" > "$NFCP"
    elif ! grep -q 'name="os_ver"' "$NFCP"; then
        sed -i 's#</map>#    <string name="os_ver">15</string>\n</map>#' "$NFCP"
    fi
    # The NFC stack keeps its state in /data/nfc (NFA_STORAGE in libnfc-nci.conf). Without the
    # directory nfa_nv_co_write fails with ENOENT, initialisation never completes and the
    # watchdog kills the service after 90 s.
    mkdir -p "$DATA/nfc" "$DATA/misc/nfc/logs" 2>/dev/null
    $BB chown 1027:1027 "$DATA/nfc" "$DATA/misc/nfc" "$DATA/misc/nfc/logs" 2>/dev/null
    $BB chmod 770 "$DATA/nfc" "$DATA/misc/nfc" "$DATA/misc/nfc/logs" 2>/dev/null
    $BB chcon u:object_r:system_data_file:s0 "$DATA/nfc" "$DATA/misc/nfc" "$DATA/misc/nfc/logs" 2>/dev/null
    $BB chown -R 1027:1027 "$NFCD/shared_prefs" 2>/dev/null
    $BB chmod 660 "$NFCP" 2>/dev/null
    $BB chcon -R u:object_r:system_data_file:s0 "$NFCD/shared_prefs" 2>/dev/null
fi


# A guest that is killed hard (the host reboots when its boot checker reacts to a crash) can
# leave a state file zero-filled: "Failed to read access.abx: Unexpected magic 00000000" then
# crash-loops system_server, and a zeroed packages.xml makes the package manager forget the app
# uids, which wipes app data. Keep a copy of every healthy small state file and put it back when
# the real one comes back zero-filled (a file with no copy is set aside so the guest recreates it).
BAK="$DATA/.gsiboot_bak"
for f in $(find "$DATA/system" "$DATA/system_de/0" "$DATA/misc/apexdata/com.android.permission" -maxdepth 3 -type f -size +0 -size -3000k \( -name '*.xml' -o -name '*.abx' -o -name '*.list' -o -name '*.reservecopy' \) 2>/dev/null); do
    rel=${f#$DATA/}
    case "$rel" in system/package_cache/*|system/.aasa/*|system/dropbox/*) continue ;; esac
    if [ "$($BB od -An -tx1 -N4 "$f" 2>/dev/null | $BB tr -d ' \n')" = "00000000" ]; then
        if [ -s "$BAK/$rel" ]; then
            cp -p "$BAK/$rel" "$f" 2>/dev/null && log "restored zero-filled state file from backup: $rel"
        else
            mv -f "$f" "$f.zeroed" 2>/dev/null && log "set aside zero-filled state file: $rel"
        fi
    else
        mkdir -p "$BAK/$(dirname "$rel")" 2>/dev/null
        cp -p "$f" "$BAK/$rel" 2>/dev/null
    fi
done

log "7. helper scripts live inside the guest data"
cp -f "$STAGE/guest_helpers.sh" "$DATA/local/tmp/guest_helpers.sh" 2>/dev/null
[ -f "$STAGE/fake_services.txt" ] && cp -f "$STAGE/fake_services.txt" "$DATA/fake_services.src" 2>/dev/null
chmod 755 "$DATA/local/tmp/guest_helpers.sh" 2>/dev/null

log "8. guest-only app data (no host tree is bridged)"
[ -d "$STAGE/mask" ] && log "host framework masked (init cannot start app_process while the guest runs)"
# [overlay: guest_only_data] The guest's app data lives entirely in its own userdata image.
# Earlier versions bind-mounted the guest's trees over /data/app, /data/app-staging,
# /data/user, /data/user_de, /data/dalvik-cache, /data/misc/profiles and /data/data, because
# the host's installd/artd answered some calls. Those bridges were the data-loss vector: the
# guest's PackageManagerService runs reconcileAppsData at boot and DELETES every directory
# whose package it does not know (it removed 266 of the host's app dirs), so any boot where a
# bridge was missing, or that ran while the host framework was up, destroyed host data.
# The guest now starts its own installd (gsi_inner.sh) and writes only into $DATA, so no host
# path is ever covered and there is nothing to reconcile on the host's side.
# Record what the host really has: gsi_return.sh compares this after the session and reports
# any entry that changed (it should never change now).
ls -1 /data/user/0 2>/dev/null | $BB sort > "$STAGE/host_manifest_ce"
ls -1 /data/user_de/0 2>/dev/null | $BB sort > "$STAGE/host_manifest_de"
ls -1 /data/app 2>/dev/null | $BB sort > "$STAGE/host_manifest_app"
# [overlay: host_tombstone_quiet] The host's MIUI crash reporter (com.miui.daemon) reads every
# crash dump in /data/miuilog/stability/nativecrash/tombstones and dies on the newer header
# ("pid: 12370, ppid: 8558" -> NumberFormatException in TombstoneParser.parseProcess). Android
# restarts it, it reads the same dump and dies again: the last session had ~100 restarts in 90 s,
# each one a fresh JVM plus a new tombstone, while the guest was booting - CPU burn, and the
# guest's logcat (shared logd) was unusable. Hold back the dumps its parser cannot read for the
# session; gsi_return.sh puts them back untouched.
HOST_TOMB=/data/miuilog/stability/nativecrash/tombstones
if ov_on host_tombstone_quiet && [ -d "$HOST_TOMB" ]; then
    rm -rf "$STAGE/host_tombstones_held"
    mkdir -p "$STAGE/host_tombstones_held"
    held=0
    for t in "$HOST_TOMB"/tombstone_*; do
        [ -f "$t" ] || continue
        grep -qa "ppid:" "$t" || continue
        mv "$t" "$STAGE/host_tombstones_held/" 2>/dev/null && held=$((held + 1))
    done
    [ "$held" -gt 0 ] && log "host crash reporter: held back $held newer-format dump(s) for the session"
    chmod 700 "$STAGE/host_tombstones_held" 2>/dev/null
fi
# Remove bridges left by an older session (only loop-backed ones are ours - a /data mount
# that is not on a loop device belongs to the host and is never touched), then prove every
# one of those paths is a plain host directory again. A half-removed bridge is the exact
# state in which a guest boot deletes host data, so this aborts instead of continuing.
for d in app app-staging user user_de dalvik-cache misc/profiles data; do
    if $BB grep " /data/$d " /proc/mounts 2>/dev/null | $BB grep -q '^/dev/block/loop'; then
        $BB umount "/data/$d" 2>/dev/null || $BB umount -l "/data/$d" 2>/dev/null
        log "removed an old bridge over /data/$d"
    fi
done
for d in app app-staging user user_de dalvik-cache misc/profiles data; do
    if $BB grep " /data/$d " /proc/mounts 2>/dev/null | $BB grep -q '^/dev/block/loop'; then
        log "FATAL: /data/$d is still bridged into the guest; refusing to start"
        cleanup_mounts; exit 1
    fi
done
[ -d /data/data ] && [ -e /data/data/.gsiboot_guest ] && log "note: /data/data carries a marker from an older session"
# The guest's own trees. installd and vold create the per-package directories inside these.
for d in app app-staging user user_de dalvik-cache misc/profiles; do
    mkdir -p "$DATA/$d" 2>/dev/null
    chown 1000:1000 "$DATA/$d" 2>/dev/null
    chmod 771 "$DATA/$d" 2>/dev/null
done
log "guest app data: /data/app, /data/user, /data/user_de, /data/data stay inside the image"

is_mounted "$ROOTFS/data" || $BB mount --bind "$DATA" "$ROOTFS/data"
# [safety] The host's KernelSU directory (/data/adb: modules, su, ksud) is visible to the
# guest READ-ONLY, and never writable: a guest that cleans or rewrites /data/adb used to
# take the phone's root install with it. Read-only keeps `su` working (ksud lives there)
# while making the guest unable to delete a single module. The guest also gets its own
# copy of the two binaries, so a failed read-only bind cannot break `su` either.
mkdir -p "$DATA/adb/ksu/bin" "$DATA/apex" 2>/dev/null
for b in ksud:ksud ksu/bin/busybox:busybox; do
    src=/data/adb/${b%%:*}; dst=$DATA/adb/${b##*:}
    [ -f "$src" ] && [ ! -f "$dst" ] && cp "$src" "$dst" && chmod 755 "$dst"
done
[ -f "$DATA/adb/busybox" ] && cp "$DATA/adb/busybox" "$DATA/adb/ksu/bin/busybox" 2>/dev/null
if ! is_mounted "$ROOTFS/data/adb"; then
    if $BB mount --bind /data/adb "$ROOTFS/data/adb" 2>/dev/null; then
        $BB mount -o remount,ro,bind "$ROOTFS/data/adb" 2>/dev/null || $BB mount -o remount,ro "$ROOTFS/data/adb" 2>/dev/null
        log "host /data/adb shared read-only (guest cannot delete root modules)"
    else
        log "host /data/adb not shared; the guest uses its own copy"
    fi
fi
# The host's /data/apex holds the host's updatable APEX payloads; the guest mounts the
# image's own modules, so this stays a private empty directory inside the guest image.
is_mounted "$ROOTFS/data/apex" || true
if [ "$SHARE_MEDIA" = 1 ]; then
    is_mounted "$ROOTFS/data/media" || $BB mount --bind /data/media "$ROOTFS/data/media"
    log "host /data/media shared into the guest"
fi

log "9. su bridge"
if ! is_mounted "$ROOTFS/system/xbin"; then
    mkdir -p "$ROOTFS/system/xbin" 2>/dev/null
    $BB mount -t tmpfs tmpfs "$ROOTFS/system/xbin"
    SU_SRC=/data/adb/ksud
    [ -f "$SU_SRC" ] || SU_SRC=$(which su 2>/dev/null)
    [ -f "$SU_SRC" ] && cp "$SU_SRC" "$ROOTFS/system/xbin/su" && chmod 755 "$ROOTFS/system/xbin/su"
    # The guest scripts use busybox, which lived at the host's /data/adb/ksu/bin path.
    # That path is read-only for the guest now, so leave a copy where it can never vanish.
    BB_SRC=$STAGE/busybox
    [ -f "$BB_SRC" ] || BB_SRC=/data/adb/ksu/bin/busybox
    [ -f "$BB_SRC" ] || BB_SRC=$(which busybox 2>/dev/null)
    [ -f "$BB_SRC" ] && cp "$BB_SRC" "$ROOTFS/system/xbin/busybox" && chmod 755 "$ROOTFS/system/xbin/busybox"
fi

log "10. APEX set"
for m in $($BB awk -v r="$ROOTFS/apex" '$2 ~ "^"r {print $2}' /proc/mounts | $BB sort -r); do
    $BB umount -l "$m" 2>/dev/null
done
$BB mount -t tmpfs tmpfs "$ROOTFS/apex"
cp -a /apex/apex-info-list.xml "$ROOTFS/apex/" 2>/dev/null
chmod 644 "$ROOTFS/apex/apex-info-list.xml" 2>/dev/null

# Payloads are extracted once from the image's own .apex/.capex files and cached.
# The cache belongs to one system image; a different selected image invalidates it.
[ "$(cat "$STAGE/apex_cache/.img" 2>/dev/null)" = "$SYSTEM_IMG" ] || $BB rm -rf "$STAGE/apex_cache"
mkdir -p "$STAGE/apex_cache"
echo "$SYSTEM_IMG" > "$STAGE/apex_cache/.img"
# Fresh module -> container-file map for apexinfo (rebuilt on every prepare).
rm -rf "$STAGE/apex_map"
mkdir -p "$STAGE/apex_map"
for src in "$ROOTFS"/system/apex/*.capex "$ROOTFS"/system/apex/*.apex; do
    [ -f "$src" ] || continue
    base=$($BB basename "$src")
    cache="$STAGE/apex_cache/${base%.*}"
    img="$cache.img"
    # Neither the file name nor the extension can be trusted: AxisGSI ships
    # com.google.android.art_compressed.apex, which is a capex (holds
    # original_apex) whose real name is com.android.art.
    if [ ! -s "$img" ] || [ ! -s "$cache.name" ]; then
        inner="$src"
        if $BB unzip -l "$src" 2>/dev/null | $BB grep -q original_apex; then
            $BB unzip -p "$src" original_apex > "$STAGE/apex_tmp.apex" 2>/dev/null
            inner="$STAGE/apex_tmp.apex"
        fi
        $BB unzip -p "$inner" apex_payload.img > "$img" 2>/dev/null
        # apex_manifest.pb starts with field 1 (name): 0x0A <len> <name>
        $BB unzip -p "$inner" apex_manifest.pb > "$STAGE/apex_manifest.pb" 2>/dev/null
        len=$($BB od -An -tu1 -j1 -N1 "$STAGE/apex_manifest.pb" 2>/dev/null | $BB tr -d ' ')
        n=""
        [ -n "$len" ] && n=$($BB dd if="$STAGE/apex_manifest.pb" bs=1 skip=2 count="$len" 2>/dev/null)
        case "$n" in ''|*[!a-z0-9._]*) n=${base%.*} ;; esac
        echo "$n" > "$cache.name"
        rm -f "$STAGE/apex_tmp.apex" "$STAGE/apex_manifest.pb"
    fi
    name=$(cat "$cache.name" 2>/dev/null)
    [ -s "$img" ] && [ -n "$name" ] || { rm -f "$img" "$cache.name"; log "no payload in $base"; continue; }
    # Where the guest finds this module's container. apexinfo reads this map so
    # PackageManagerService parses a real (Android 15) file: the image's file
    # names do not always match the module names (art -> art_compressed), and a
    # synthetic /system/apex/<name>.apex path either does not exist or, via the
    # old host bind, resolved to an Android 17 container the A15 parser rejects.
    echo "/system/apex/$base" > "$STAGE/apex_map/$name"
    mkdir -p "$ROOTFS/apex/$name"
    L=$(attach_loop "$img") || { log "no loop for $name"; continue; }
    # APEX payloads are ext4 or EROFS too.
    fst=$(fs_type_of "$img")
    if [ "$fst" = erofs ]; then fopt=ro; else fopt=ro,errors=continue; fi
    $BB mount -t $fst -o $fopt "$L" "$ROOTFS/apex/$name" && log "apex $name ($fst)"
done
# Deliberately NOT binding the host's /system/apex over the image's (it used to
# be). Those containers are Android 17 and the guest's A15 PackageManagerService
# refuses to parse them ("Requires newer sdk version #37"). The guest must see
# the image's own Android 15 containers; apexinfo maps every active module to
# them via $STAGE/apex_map.
# Anything the image did not ship comes from the host (conscrypt, tzdata, ...).
for a in /apex/*; do
    [ -d "$a" ] || continue
    b=$($BB basename "$a")
    case "$b" in *samsung*|*@*) continue ;; esac
    if ! is_mounted "$ROOTFS/apex/$b"; then
        mkdir -p "$ROOTFS/apex/$b"
        $BB mount --bind "$a" "$ROOTFS/apex/$b" 2>/dev/null
    fi
done

log "ALL MOUNTS PREPARED"
