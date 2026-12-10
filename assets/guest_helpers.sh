#!/system/bin/sh
# Runs inside the guest (as root, after pivot). Sub-commands:
#   storage   create the shared-storage dirs (Android/data, Download, ...)
#   net       repair routing into a private table (guest cannot reach host netd)
#   wifi      keep asking for Wi-Fi until the framework says it is enabled
#   loop      run both every 10 s once the guest has booted
case "$1" in
wifi)
    # [overlay: wifi_on] cmd wifi answers (exit 0) before WifiService is ready, so the one-shot
    # switch in gsi_switch.sh left Wi-Fi off for the whole session. Retry until the framework
    # reports it enabled.
    i=0
    while [ $i -lt 40 ]; do
        # The framework prints "Wifi is enabled" (no hyphen); accept both spellings.
        if cmd wifi status 2>/dev/null | grep -qiE "wi-?fi is enabled"; then
            echo "wifi: enabled after $i attempt(s)"
            exit 0
        fi
        cmd wifi set-wifi-enabled enabled >/dev/null 2>&1
        i=$((i + 1))
        sleep 5
    done
    echo "wifi: still off after 40 attempts"
    ;;
storage)
    # No FUSE layer in the guest: apps open /storage/emulated/0 directly, so the tree must be
    # traversable and the shared folders writable by everyone (media_rw-only blocked all saves).
    chmod 0755 /data/media /data/media/0 2>/dev/null
    [ -f /data/system/packages.list ] || exit 0
    while read -r pkg uid rest; do
        case "$uid" in ''|*[!0-9]*) continue ;; esac
        # App data dirs (/data/user/0, /data/user_de/0) are the guest installd's job. This
        # used to create and "chown -R uid:uid" them every 10 s, which broke the per-app
        # cache groups and fought installd; together with a recursive chown in
        # gsi_prepare.sh it made every app's data reset on each boot.
        for k in data media obb; do
            p="/data/media/0/Android/$k/$pkg"
            [ -d "$p" ] && continue
            mkdir -p "$p" && chown "$uid:1078" "$p" && chmod 0770 "$p"
        done
    done < /data/system/packages.list
    for d in Pictures Pictures/Screenshots DCIM DCIM/Camera Movies Music Documents Alarms \
             Notifications Podcasts Ringtones Download; do
        [ -d "/data/media/0/$d" ] || { mkdir -p "/data/media/0/$d"; chown 1023:1023 "/data/media/0/$d"; chmod 0777 "/data/media/0/$d"; }
    done
    # Without FUSE nothing translates ownership: a picture saved by Pinterest is mode 0750 and
    # owned by Pinterest, so the Gallery (another uid) found it unreadable and called it
    # corrupt. Make the shared media folders readable and writable by every app.
    for d in Pictures DCIM Movies Music Documents Alarms Notifications Podcasts Ringtones Download; do
        [ -d "/data/media/0/$d" ] && chmod -R a+rwX "/data/media/0/$d" 2>/dev/null
    done
    ;;
net)
    iface=""
    if ip -4 addr show wlan0 2>/dev/null | grep -q "inet "; then iface=wlan0
    else
        for d in $(ip -o link show 2>/dev/null | awk -F': ' '{print $2}' | grep '^rmnet_data'); do
            ip -4 addr show "$d" 2>/dev/null | grep -q "inet " && { iface=$d; break; }
        done
    fi
    [ -z "$iface" ] && exit 0
    subnet=$(ip route show table all 2>/dev/null | awk -v d="$iface" \
        '$2=="dev" && $3==d && $0 ~ /scope link/ && $1 ~ /^[0-9.]+\// {print $1; exit}')
    [ -z "$subnet" ] && exit 0
    gw=$(ip route show table all 2>/dev/null | awk -v d="$iface" \
        '$1=="default" && $2=="via" && $4=="dev" && $5==d {print $3; exit}')
    [ -z "$gw" ] && gw="${subnet%.*}.1"
    ip route replace "$subnet" dev "$iface" table 4242 2>/dev/null
    ip route replace default via "$gw" dev "$iface" table 4242 2>/dev/null
    cur=$(ip rule show 2>/dev/null | awk '/^14999:/{print $NF; exit}')
    if [ "$cur" != "4242" ]; then
        ip rule del priority 14999 2>/dev/null
        ip rule add from all lookup 4242 priority 14999 2>/dev/null
    fi
    ;;
loop)
    while true; do
        sleep 10
        [ "$(getprop sys.boot_completed)" = 1 ] || continue
        sh /data/local/tmp/guest_helpers.sh net
        sh /data/local/tmp/guest_helpers.sh storage
    done
    ;;
esac
exit 0
