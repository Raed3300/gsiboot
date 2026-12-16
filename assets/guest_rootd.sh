#!/system/bin/sh
# Runs inside the guest's mount namespace (started by gsi_inner.sh, before the zygote).
# Starts GsiBoot's root daemon with an allowlist so the guest GsiBoot app and any app the
# user grants can run commands as root. Nothing here touches the host's SELinux policy;
# only the live mode is changed, and gsi_return.sh puts the host's mode back.
D=/data/local/tmp
BIN=$D/gsiboot-rootd
SOCK=$D/gsiboot-rootd.sock
LOG=$D/gsiboot-rootd.log
ALLOW=$D/gsiboot-rootd.allow
AUDIT=$D/gsiboot-rootd.audit
REQUESTS=$D/gsiboot-rootd.requests
DENIALS=$D/gsiboot-rootd.denials
APPDATA=/data/user/0/com.gsiboot

log() { echo "[rootd] $*"; echo "[rootd] $*" >> "$LOG"; }

[ -x "$BIN" ] || { log "no $BIN; guest root disabled"; exit 0; }
mkdir -p "$D" 2>/dev/null
[ -f "$ALLOW" ] || : > "$ALLOW"
: > "$AUDIT"; : > "$REQUESTS"; : > "$DENIALS"
chmod 666 "$ALLOW" "$AUDIT" "$REQUESTS" "$DENIALS" 2>/dev/null
rm -f "$SOCK"
: > "$LOG"
chmod 644 "$LOG" 2>/dev/null

# `any` lets rootd derive the GsiBoot app uid from its data directory: the package manager
# assigns that uid at install time, after this daemon has already started.
"$BIN" "$SOCK" any "$LOG" "$ALLOW" "$APPDATA" "$REQUESTS" "$AUDIT" "$DENIALS" </dev/null >/dev/null 2>&1 &
PID=$!
echo "$PID" > "$D/gsiboot-rootd.pid"

i=0
while [ ! -S "$SOCK" ] && [ $i -lt 50 ]; do sleep 0.1; i=$((i + 1)); done
if [ ! -S "$SOCK" ]; then
    log "daemon did not create $SOCK (pid $PID, $(cat "$LOG" 2>/dev/null | tail -n 3))"
    exit 1
fi
chmod 666 "$SOCK" 2>/dev/null
log "started pid=$PID socket=$SOCK"

# Answer `su` with the rootd client unless the guest_magisk overlay already set up Magisk.
# /system/xbin is a tmpfs created by gsi_prepare.sh, so this is guest-only.
if [ -x "$D/gsisu" ]; then
    cp -f "$D/gsisu" "/system/xbin/gsisu" 2>/dev/null && chmod 755 "/system/xbin/gsisu" 2>/dev/null
    if [ ! -d /debug_ramdisk/.magisk ]; then
        rm -f "/system/xbin/su" 2>/dev/null
        if cp -f "$D/gsisu" "/system/xbin/su" 2>/dev/null; then
            chmod 755 "/system/xbin/su" 2>/dev/null
            log "su now uses the GsiBoot root daemon"
        else
            log "WARNING: could not install /system/xbin/su"
        fi
    else
        log "Magisk su detected; leaving it in place (GsiBoot uses its own socket)"
    fi
fi

# Give the daemon the kernel domain. Writes to attr/current are refused once enforcing,
# so drop to permissive for the transition even when the host asked for enforcing.
if [ "$(getenforce 2>/dev/null)" != "Permissive" ]; then
    setenforce 0 2>/dev/null
fi
KERNEL_DOMAIN=0
if [ "$(getenforce 2>/dev/null)" = "Permissive" ]; then
    if echo "u:r:kernel:s0" > "/proc/$PID/attr/current" 2>/dev/null; then
        KERNEL_DOMAIN=1
        log "domain $(cat "/proc/$PID/attr/current" 2>/dev/null)"
    else
        log "WARNING: could not set u:r:kernel:s0; the daemon stays in $(cat "/proc/$PID/attr/current" 2>/dev/null)"
    fi
else
    log "WARNING: SELinux could not be set permissive; the daemon stays in $(cat "/proc/$PID/attr/current" 2>/dev/null)"
fi

# Record live SELinux denials so the Root page can explain what enforcing blocked.
capture_denials() {
    {
        dmesg 2>/dev/null | grep -E 'avc: *denied' | tail -n 120
        logcat -d -b main -b system 2>/dev/null | grep -E 'avc: *denied' | tail -n 120
    } >> "$DENIALS" 2>/dev/null
    chmod 666 "$DENIALS" 2>/dev/null
}

# The host setting decides the final mode. Permissive is the default because a guest
# without its own policy cannot pass every check; enforcing is offered for users who want it.
if [ "${SELINUX_PERMISSIVE:-1}" = 1 ]; then
    log "SELinux permissive (host setting)"
elif [ "$KERNEL_DOMAIN" = 1 ]; then
    if setenforce 1 2>/dev/null && [ "$(getenforce 2>/dev/null)" = "Enforcing" ]; then
        log "SELinux enforcing (rootd in kernel domain; denials recorded in $DENIALS)"
        sleep 1
        capture_denials
    else
        log "WARNING: setenforce 1 was refused; SELinux is $(getenforce 2>/dev/null)"
        capture_denials
    fi
else
    # Enforcing without the daemon in the kernel domain would lock the guest app out of
    # every root action, so keep the session usable and say why.
    log "SELinux left permissive: the enforcing request needs the kernel domain transition"
    capture_denials
fi
