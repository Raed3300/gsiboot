#!/usr/bin/env bash
# Desktop tests for pure Java helpers and archive extraction (no device needed).
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
PLATFORM_DIR="$(find "$SDK/platforms" -mindepth 1 -maxdepth 1 2>/dev/null | sort -V | tail -n 1)"
ANDROID_JAR="$PLATFORM_DIR/android.jar"

if [ -z "$PLATFORM_DIR" ] || [ ! -f "$ANDROID_JAR" ]; then
    echo "Android platforms not found under $SDK (set ANDROID_HOME)." >&2
    exit 1
fi

OUT="$ROOT/build/tests"
rm -rf "$OUT"
mkdir -p "$OUT"

javac --release 8 -cp "$ANDROID_JAR:$ROOT/libs/*" -d "$OUT" \
    "$ROOT/tests/com/gsiboot/DesktopTests.java" \
    "$ROOT/src/com/gsiboot/Names.java" \
    "$ROOT/src/com/gsiboot/ImageStream.java" \
    "$ROOT/src/com/gsiboot/Root.java" \
    "$ROOT/src/com/gsiboot/GuestMode.java" \
    "$ROOT/src/com/gsiboot/Update.java" \
    "$ROOT/src/com/gsiboot/Net.java" \
    "$ROOT/src/com/gsiboot/Diagnostics.java" \
    "$ROOT/src/com/gsiboot/TempRoot.java" \
    "$ROOT/src/com/gsiboot/Busybox.java" \
    "$ROOT/src/com/gsiboot/FreeSpace.java" \
    "$ROOT/src/com/gsiboot/ImageMeta.java" \
    "$ROOT/src/com/gsiboot/Sources.java" \
    "$ROOT/src/com/gsiboot/BootProfiles.java" \
    "$ROOT/src/com/gsiboot/Storage.java" \
    "$ROOT/src/com/gsiboot/BootDiag.java" \
    "$ROOT/src/com/gsiboot/GuestRoot.java" \
    "$ROOT/src/com/gsiboot/GuestSlots.java" \
    "$ROOT/src/com/gsiboot/DownloadQueue.java" \
    "$ROOT/src/com/gsiboot/HostApps.java" \
    "$ROOT/src/com/gsiboot/L.java"

java -cp "$OUT:$ANDROID_JAR:$ROOT/libs/*" com.gsiboot.DesktopTests
