#!/system/bin/sh
# Runs inside the guest mount namespace, in the background, a while after the guest started (overlay art_compile).
# The guest never runs init, so nothing builds the ART boot image: the runtime starts without one and every app
# starts from interpreted code (the system image's own precompiled code is rejected without a matching image).
#   1. odrefresh builds the boot image + system_server artifacts into /data/misc/apexdata/com.android.art (once).
#   2. dex2oat compiles the launcher, SystemUI, Settings and a few more against it into the guest's /data/dalvik-cache/arm64,
#      where the runtime looks for the code of an app whose own folder is read-only. (They used to go into an overlayfs layer
#      over the app folders; on a Redmi 14C that made the package manager lose SystemUI, Settings, Dialer and the launcher on
#      the second boot.) The guest has no usable ART service, so "cmd package compile" cannot do this.
# Both take effect at the NEXT start of the app (the boot image: of the zygote). Only guest data is written.
export ANDROID_ROOT=/system ANDROID_DATA=/data ANDROID_ART_ROOT=/apex/com.android.art
export ANDROID_I18N_ROOT=/apex/com.android.i18n ANDROID_TZDATA_ROOT=/apex/com.android.tzdata
while IFS= read -r l; do
    case "$l" in BOOTCLASSPATH=*|DEX2OATBOOTCLASSPATH=*|SYSTEMSERVERCLASSPATH=*|STANDALONE_SYSTEMSERVER_JARS=*) export "$l" ;; esac
done < /data/zygote_env
LOG=/data/art_tune.log
# Pure background work: keep it off the fast cores the UI runs on. Started with the shell's own group it competed with SystemUI and the
# launcher (a first boot with a network compiled for 22 minutes next to Play Store's first sync and the whole UI stuttered, CPU
# pressure above 80 % with most cores idle). Children (odrefresh, dex2oat) inherit the group.
for g in /dev/cpuctl/background /dev/cpuset/background; do [ -w $g/cgroup.procs ] && echo $$ > $g/cgroup.procs 2>/dev/null; done
C=/data/misc/apexdata/com.android.art/dalvik-cache
OUT=/data/dalvik-cache/arm64
# <apk path>:<package> entries to compile. ART_APPS can replace the list. By default the list is built from the packages this
# image really has: its home app, SystemUI, Settings and the usual dialer / gallery / launcher names of the common images, so the
# same script serves One UI, ColorOS, LineageOS, EvoX and plain AOSP. Only apps in a read-only system partition qualify (the code of
# an app in /data is compiled by the package manager itself).
if [ -z "$ART_APPS" ]; then
    HOME_PKG=$(cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN 2>/dev/null | tail -n 1 | cut -d/ -f1)
    APPS=""
    for PKG in $HOME_PKG com.android.systemui com.android.settings com.sec.android.app.launcher com.android.launcher3 \
        com.google.android.apps.nexuslauncher com.samsung.android.dialer com.google.android.dialer com.android.dialer \
        com.sec.android.gallery3d com.google.android.apps.photos com.android.documentsui com.android.permissioncontroller \
        com.google.android.inputmethod.latin com.android.vending com.google.android.documentsui com.android.deskclock \
        com.android.calculator2 com.android.messaging com.android.contacts com.android.gallery3d org.lineageos.aperture; do
        [ -n "$PKG" ] || continue
        P=$(pm path $PKG 2>/dev/null | head -n 1 | cut -d: -f2)
        case "$P" in /system/*|/system_ext/*|/product/*|/vendor/*|/odm/*) ;; *) continue ;; esac
        case " $APPS " in *" $P:$PKG "*) continue ;; esac
        APPS="$APPS $P:$PKG"
    done
else
    APPS=$ART_APPS
fi
echo "start $(date +%T)" > $LOG
echo "compiling: $APPS" >> $LOG
mkdir -p $C $OUT
/apex/com.android.art/bin/odrefresh --check >> $LOG 2>&1; rc=$?
echo "odrefresh check rc=$rc" >> $LOG
if [ "$rc" != 0 ]; then
    nice -n 19 /apex/com.android.art/bin/odrefresh --compile >> $LOG 2>&1
    echo "odrefresh compile rc=$? $(date +%T)" >> $LOG
fi
[ -f $C/arm64/boot.art ] || { echo "no boot image, giving up" >> $LOG; exit 1; }
# The runtime only uses compiled code made for exactly its own CPU feature set (a different variant gets the code rejected and
# the app runs uncompiled): take the string from the boot image odrefresh just built for this very runtime (e.g. a53,crc,-lse,...).
FEAT=$(/apex/com.android.art/bin/oatdump --oat-file=$C/arm64/boot.oat --header-only 2>/dev/null | grep -A1 "INSTRUCTION SET FEATURES" | tail -n 1)
[ -n "$FEAT" ] || FEAT=default
echo "cpu features: $FEAT" >> $LOG
for PAIR in $APPS; do
    APK=${PAIR%%:*}; PKG=${PAIR##*:}
    [ -f "$APK" ] || continue
    NAME=${APK##*/}; NAME=${NAME%.apk}
    # dalvik-cache name of the code for $APK: the path with every / turned into @, plus @classes.dex. The runtime looks for the oat
    # file under exactly this name (named .odex it opened only the vdex and the app ran uncompiled); the vdex is the same with .vdex.
    ESC=$(echo "${APK#/}" | tr '/' '@')
    ODEX=$OUT/$ESC@classes.dex
    # The runtime only accepts compiled code made for the app's exact class loader context, i.e. the shared
    # libraries it declares (uses-library), in order. The package manager lists them as "usesLibraryFiles".
    LIBS=$(dumpsys package $PKG 2>/dev/null | sed -n '/usesLibraryFiles:/,/timeStamp=/p' | grep -E '^ +/' | tr -d ' ')
    CLC='PCL[]'
    if [ -n "$LIBS" ]; then
        CLC='PCL[]{'; sep=''
        for l in $LIBS; do CLC="$CLC${sep}PCL[$l]"; sep='#'; done
        CLC="$CLC}"
    fi
    # up to date: newer than the boot image AND made for this context
    if [ -f $ODEX ] && [ $ODEX -nt $C/arm64/boot.art ] && [ "$(cat /data/art_clc_$NAME 2>/dev/null)" = "$CLC|$FEAT" ]; then
        echo "$NAME: up to date ($CLC)" >> $LOG; continue
    fi
    nice -n 19 /apex/com.android.art/bin/dex2oat64 --android-root=out/empty --no-abort-on-hard-verifier-error       --no-abort-on-soft-verifier-error --compilation-reason=bg-dexopt --compiler-filter=speed       --instruction-set=arm64 --instruction-set-features=$FEAT -j2       --runtime-arg -Xbootclasspath:$BOOTCLASSPATH       --boot-image=$C/boot.art:$C/boot-framework-adservices.art       --dex-file=$APK --dex-location=$APK --oat-file=$ODEX --oat-location=$ODEX       --class-loader-context="$CLC" >> $LOG 2>&1
    rc=$?
    if [ $rc = 0 ]; then
        echo "$CLC|$FEAT" > /data/art_clc_$NAME
        chmod 644 $ODEX ${ODEX%.dex}.vdex 2>/dev/null
        FRESH="$FRESH $PKG"
        # The home app and SystemUI are what the user sees: put them on the new code as soon as it exists, not after the last app.
        case "$PKG" in "$HOME_PKG"|com.android.systemui)
            if grep -qa "dalvik-cache/boot.art" /proc/$(pidof zygote64 | cut -d' ' -f1)/maps 2>/dev/null; then
                for P in $(pidof $PKG); do kill $P 2>/dev/null; done
                FRESH=${FRESH% $PKG}
                echo "$PKG: restarted onto the new code" >> $LOG
            fi ;;
        esac
    fi
    echo "$NAME: dex2oat rc=$rc context=$CLC $(date +%T)" >> $LOG
done
chmod 711 $OUT 2>/dev/null
# Code made just now is only used by processes that start afterwards. The ones that run all the time (home app, SystemUI, the
# dialer and Settings if open) are restarted once, so the very first session does not stay on the slow uncompiled code. Their
# own supervisors start them again. Only when something new was compiled (never on a normal boot), and only if the zygote
# really maps the boot image (otherwise the new code would be ignored anyway).
if [ -n "$FRESH" ] && grep -qa "dalvik-cache/boot.art" /proc/$(pidof zygote64 | cut -d' ' -f1)/maps 2>/dev/null; then
    sleep 5
    for PKG in $FRESH; do
        for P in $(pidof $PKG); do kill $P 2>/dev/null; done
    done
    echo "restarted:$FRESH" >> $LOG
fi
echo "done $(date +%T)" >> $LOG
