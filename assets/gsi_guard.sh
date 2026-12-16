#!/system/bin/sh
# Dead-man switch for a guest session. Started by gsi_switch.sh; gives the phone back
# when the guest dies, or when no window manager answers within BOOT_TIMEOUT.
#
# It lives in its own file because as an inline `$BB sh -c '...'` argument inside
# gsi_switch.sh every awk/sed quoting level had to be escaped by hand, and one of those
# escapes broke the whole loop: the guard silently never ran, a dead guest left the host
# down, and a healthy boot was returned early.
STAGE=/data/local/tmp/gsiboot
. "$STAGE/common.sh"
BOOT_TIMEOUT=${BOOT_TIMEOUT:-900}
echo $$ > "$STAGE/deadman.pid"
i=0
miss=0
zg_seen=0
zg_miss=0
lowcount=0
GESTURE_PID=""
reason=""
detail=""
result="failed"
# Power + Volume Down held for 5 s asks for the host back at any time in the session.
rm -f "$STAGE/return_request"
if [ -x "$STAGE/gsigesture" ]; then
    "$STAGE/gsigesture" "$STAGE/return_request" $$ </dev/null >>"$STAGE/guard.log" 2>&1 &
    GESTURE_PID=$!
fi
while true; do
    if [ -f "$STAGE/return_request" ]; then
        reason="gesture"
        detail=$(tr '\n' ' ' < "$STAGE/return_request" 2>/dev/null)
        result="returned"
        echo "$(date) return gesture requested ($detail), reverting" >> "$STAGE/guard.log"
        break
    fi
    P=$(cat "$STAGE/takeover.pid" 2>/dev/null)
    STATE=""
    [ -n "$P" ] && STATE=$(awk '{print $3}' "/proc/$P/stat" 2>/dev/null)
    alive=0
    # Grace period: a cold guest spends its first minute mounting APEXes and forking
    # zygote, and during that window no probe is trustworthy. Never revert inside it.
    [ "$i" -lt 60 ] && alive=1
    # The pid probe: a zombie still answers kill -0, and a dead guest leaves one behind
    # until its parent reaps it, so the state character decides.
    if [ -n "$STATE" ] && [ "$STATE" != "Z" ] && [ "$STATE" != "X" ]; then alive=1; fi
    # The marker may only extend the grace period, never outlive a dead pid: an inner
    # shell that is SIGKILLed leaves it behind, and trusting it kept the host down.
    if [ "$alive" = 0 ] && [ -f "$STAGE/session_live" ] && [ "$i" -lt 90 ]; then alive=1; fi
    MARK="no"; [ -f "$STAGE/session_live" ] && MARK="yes"
    echo "$(date +%T) pid='$P' state='$STATE' marker=$MARK alive=$alive miss=$miss" \
        >> "$STAGE/deadman_probe.log"
    if [ "$alive" = 1 ]; then
        miss=0
    else
        miss=$((miss + 1))
    fi
    if [ "$miss" -ge 3 ]; then
        echo "$(date) guest launcher exited, reverting (pid '$P' state '$STATE')" >> "$STAGE/guard.log"
        reason="guest_exited"; result="failed"
        detail="guest launcher exited (pid '$P' state '$STATE')"
        break
    fi
    # The guest's zygote is what everything else hangs off. When it died, the guest's
    # system_server answered with a hot reconnect loop - 20 000 log lines in a few seconds
    # - which drove the CPU and the flash until MTK's kernel hang detector warm-reset the
    # phone, session and temporary root gone. Return the phone instead of letting it spin.
    # By scanning /proc, not `pidof`: the name is changed below so a killer that looks the
    # process up by name cannot find it, and pidof only matches one spelling.
    zg_pid=""
    for zp in /proc/[0-9]*; do
        # `read` is a shell builtin: no fork per process (the loop used to spawn one cat for every
        # process on the phone, twice every 3 s, which cost about 8 % of a core all session)
        read -r zc < "$zp/comm" 2>/dev/null || continue
        case "$zc" in
            zygote64|gsizygote64) zg_pid=${zp#/proc/} ;;
        esac
    done
    # The runtime renames the zygote's main thread to "main" a few seconds after it starts, so the thread
    # name alone is not a reliable handle (the guard once returned a healthy phone because of it). The
    # command line (argv[0]) never changes: fall back to it.
    [ -n "$zg_pid" ] || zg_pid=$(pidof zygote64 2>/dev/null | cut -d' ' -f1)
    # The host's lmkd is still running and is configured with kill_heaviest_task, while the
    # guest's system_server - started by hand - sits at oom_score_adj 0. With the guest and
    # the host sharing 11 GB, lmkd picked it and SIGKILLed it (and the zygote) about 90 s
    # into every session: "system_server" then vanished from the process list and the phone
    # went nowhere. Give it the same -900 init gives the host one, so the killer looks
    # elsewhere. Same for any guest process the framework marks critical.
    for sp in /proc/[0-9]*; do
        read -r sc < "$sp/comm" 2>/dev/null || continue
        [ "$sc" = "system_server" ] || continue
        read -r adj < "$sp/oom_score_adj" 2>/dev/null
        case "$adj" in
            -900|-1000) ;;
            *) echo -900 > "$sp/oom_score_adj" 2>/dev/null &&
                   echo "$(date +%T) guest system_server ${sp#/proc/} oom_score_adj $adj -> -900" >> "$STAGE/lmk_guard.log" ;;
        esac
    done
    # A recorder that cannot keep up buffers its backlog in RAM instead of dropping lines, so
    # its file rotation (-r/-n) bounds the file and never the backlog: the guest-side
    # `logcat -f` measured 7.1 GB RSS, which is what made the host's lmkd pick the guest's
    # system_server. Any recorder is expendable, so this kills the ones over 512 MB. It is a
    # backstop: the recorders themselves are bounded now (gsi_inner.sh runs none at all).
    for lp in /proc/[0-9]*; do
        read -r lc < "$lp/comm" 2>/dev/null || continue
        case "$lc" in
            logcat|dmesg) ;;
            *) continue ;;
        esac
        rss=$(awk '/^VmRSS/{print $2}' "$lp/status" 2>/dev/null)
        if [ -n "$rss" ] && [ "$rss" -gt 524288 ]; then
            echo "$(date +%T) recorder ${lp#/proc/} ($(cat "$lp/comm"), ${rss}kB RSS) killed to protect the guest" \
                >> "$STAGE/lmk_guard.log"
            kill -9 "${lp#/proc/}" 2>/dev/null
        fi
    done
    # smooth_ui (gsi_switch.sh): keep the foreground CPU boost values the phone's power service keeps resetting.
    if [ -f "$STAGE/cpuctl_want" ]; then
        while IFS== read -r cf cv; do
            [ -n "$cf" ] || continue
            read -r cur < "$cf" 2>/dev/null
            [ "$cur" = "$cv" ] || echo "$cv" > "$cf" 2>/dev/null
        done < "$STAGE/cpuctl_want"
    fi
    if [ -n "$zg_pid" ]; then
        zg_seen=1; zg_miss=0
        # The guest's zygote is started by hand, so it is not in any cgroup or name the
        # vendor's own watchdog expects. Give it a name nothing else uses: if the silent
        # SIGKILL ~90 s into each session is name-based, it stops here.
        [ "$(cat /proc/$zg_pid/comm 2>/dev/null)" = "zygote64" ] &&
            echo gsizygote64 > "/proc/$zg_pid/comm" 2>/dev/null
    elif [ "$zg_seen" = 1 ]; then
        zg_miss=$((zg_miss + 1))
        # A gap is normal now: the inner script restarts zygote 3 s after it dies, and a
        # fresh zygote takes a few seconds to listen again. Only a long absence means the
        # guest is really gone.
        if [ "$zg_miss" -ge 10 ]; then
            echo "$(date) guest zygote is gone (system_server would spin), reverting" >> "$STAGE/guard.log"
            reason="zygote_died"; result="failed"; detail="guest zygote disappeared"
            # Forensics while the wreck is still visible: the kill itself leaves no userspace
            # trace, so keep what the kernel and logd say at this instant.
            mkdir -p "$STAGE/persist" 2>/dev/null
            ps -A -o PID,PPID,OOM,NAME -o ARGS 2>/dev/null | head -200 > "$STAGE/persist/zygote_kill_ps.txt"
            dmesg 2>/dev/null | grep -av smartcharging | tail -400 > "$STAGE/persist/zygote_kill_dmesg.txt"
            logcat -d -v threadtime -t 400 2>/dev/null > "$STAGE/persist/zygote_kill_logcat.txt"
            chmod 644 "$STAGE/persist"/zygote_kill_*.txt 2>/dev/null
            break
        fi
    fi
    if [ ! -f "$STAGE/guest_up" ] && [ "$i" -ge "$BOOT_TIMEOUT" ]; then
        echo "$(date) no window manager after ${i}s, reverting" >> "$STAGE/guard.log"
        reason="boot_timeout"; result="failed"
        detail="no window manager after ${i}s (timeout ${BOOT_TIMEOUT}s)"
        break
    fi
    # Low battery: do not keep the host framework down until the phone dies. Three
    # consecutive readings below 5 % while discharging return the host to protect it.
    if [ "$i" -ge 60 ] && [ $((i % 6)) -eq 0 ]; then
        cap=$(cat /sys/class/power_supply/battery/capacity 2>/dev/null)
        bst=$(cat /sys/class/power_supply/battery/status 2>/dev/null)
        if [ -n "$cap" ] && [ "$cap" -le 5 ] 2>/dev/null && [ "$bst" != Charging ] && [ "$bst" != Full ]; then
            lowcount=$((lowcount + 1))
            echo "$(date +%T) low battery $lowcount/3: capacity=$cap% status=$bst" >> "$STAGE/guard.log"
            if [ "$lowcount" -ge 3 ]; then
                reason="low_battery"; result="returned"
                detail="battery at ${cap}% ($bst)"
                echo "$(date) battery too low ($cap%), reverting to protect the phone" >> "$STAGE/guard.log"
                break
            fi
        else
            lowcount=0
        fi
    fi
    # Heat guard. A guest stuck in a crash loop (a HyperOS image on this phone kept the GPU at 68 C and the CPU busy for half an hour)
    # heats the phone without anyone noticing, and the only way out was a hard reboot. When the battery is above 44 C, or any CPU/GPU
    # thermal zone above 90 C, for about 45 s in a row, give the phone back (the same return as a dead guest). The first two minutes
    # are skipped: the boot itself (mounting, compiling) is a short, harmless spike. The zone that tripped is logged.
    if [ "$i" -ge 120 ] && [ $((i % 9)) -eq 0 ]; then
        hot=""
        bt=$(cat /sys/class/power_supply/battery/temp 2>/dev/null)
        [ -n "$bt" ] && [ "$bt" -ge 440 ] 2>/dev/null && hot="battery=$bt"
        for z in /sys/class/thermal/thermal_zone*; do
            case "$(cat $z/type 2>/dev/null)" in BIG|MID|LITTLE|G3D|*cpu*|*CPU*|*gpu*|*GPU*)
                zt=$(cat $z/temp 2>/dev/null)
                [ -n "$zt" ] && [ "$zt" -ge 90000 ] 2>/dev/null && hot="$hot $(cat $z/type)=$zt" ;;
            esac
        done
        if [ -n "$hot" ]; then hotcount=$((${hotcount:-0} + 1)); echo "$(date +%T) hot reading $hotcount/5: $hot" >> "$STAGE/guard.log"; else hotcount=0; fi
        if [ "${hotcount:-0}" -ge 5 ]; then
            echo "$(date) too hot for about 45 s ($hot), reverting to protect the phone" >> "$STAGE/guard.log"
            reason="overheat"; result="returned"; detail="too hot for 45s: $hot"
            break
        fi
    fi
    sleep 3
    i=$((i + 3))
done
rm -f "$STAGE/deadman.pid"
[ -n "$GESTURE_PID" ] && kill -9 "$GESTURE_PID" 2>/dev/null
rm -f "$STAGE/return_request"
[ -n "$reason" ] || { reason="guest_exited"; result="failed"; detail="guard loop ended"; }
record_boot_result "$result" "$reason" "$detail"
/system/bin/sh "$STAGE/gsi_return.sh" >> "$STAGE/guard.log" 2>&1
