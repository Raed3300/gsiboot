#!/usr/bin/env bash
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"

if [ ! -d "$SDK" ]; then
    echo "Android SDK not found at $SDK. Please set ANDROID_HOME." >&2
    exit 1
fi

BT="$(find "$SDK/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1)"
PLATFORM_DIR="$(find "$SDK/platforms" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1)"
ANDROID_JAR="$PLATFORM_DIR/android.jar"

if [ -z "$BT" ] || [ -z "$ANDROID_JAR" ]; then
    echo "Android build-tools or platforms not found in SDK." >&2
    exit 1
fi

OUT="$ROOT/build"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

"$BT/aapt2" compile --dir "$ROOT/res" -o "$OUT/res.zip"

NDK="$(find "$SDK/ndk" -mindepth 1 -maxdepth 1 2>/dev/null | sort -V | tail -n 1)"
if [ -n "$NDK" ]; then
    CC="$NDK/toolchains/llvm/prebuilt/darwin-x86_64/bin/aarch64-linux-android29-clang"
    if [ ! -x "$CC" ]; then
        CC="$NDK/toolchains/llvm/prebuilt/darwin-aarch64/bin/aarch64-linux-android29-clang"
    fi
    if [ -x "$CC" ]; then
        echo "Building native components with NDK..."
        for tool in zygote_exec apexinfo renamesoname wdfeed; do
            "$CC" -static -O2 -o "$ROOT/assets/$tool" "$ROOT/native/$tool.c"
        done

        STUB_DIR="$OUT/stub"
        mkdir -p "$STUB_DIR"
        echo 'void gsiboot_stub(void) {}' > "$STUB_DIR/stub.c"
        "$CC" -shared -fPIC -nostdlib -o "$STUB_DIR/libbinder_ndr.so" "$STUB_DIR/stub.c" -Wl,-soname,libbinder_ndr.so
        "$CC" -shared -fPIC -O2 -o "$ROOT/assets/libbinder_ndk_shim.so" "$ROOT/native/binder_shim.c" -Wl,-soname,libbinder_ndr.so -Wl,--hash-style=both -Wl,-z,max-page-size=16384 "-L$STUB_DIR" -Wl,--no-as-needed -lbinder_ndr -ldl

        "$CC" -shared -fPIC -O2 -o "$ROOT/assets/libgsiboot_compat.so" "$ROOT/native/compat_preload.c" -ldl -llog

        for tool in sphalprobe apexfake svckeep; do
            "$CC" -O2 -o "$ROOT/assets/$tool" "$ROOT/native/$tool.c" -ldl -lbinder_ndk
        done

        "$CC" -O2 -o "$ROOT/assets/netperm" "$ROOT/native/netperm.c"
        "$CC" -O2 -o "$ROOT/assets/bpfpin" "$ROOT/native/bpfpin.c"

        CXX="${CC%clang}clang++"
        if [ -x "$CXX" ] && [ -f "$ROOT/third_party/lsprivilege/src/SOURCES" ]; then
            echo "Building LSPrivilege temp-root backend..."
            mkdir -p "$OUT/lib/arm64-v8a"
            ( cd "$ROOT/third_party/lsprivilege/src" && "$CXX" -O2 -std=c++23 -fno-rtti -Icore \
                -DTARGET_CONFIG_H='<kernel/target.h>' -fPIE -pie -pthread -static-libstdc++ \
                $(cat SOURCES) -o "$OUT/lib/arm64-v8a/liblsprivilege.so" )
            "$CC" -O2 -pthread -o "$OUT/lib/arm64-v8a/librootd.so" "$ROOT/native/rootd.c"
        else
            echo "Warning: LSPrivilege compiler not found, skipping temp-root backend."
        fi
    else
        echo "Warning: NDK clang compiler not found for macOS host, skipping native compilation."
    fi
else
    echo "Warning: NDK not found under $SDK/ndk, skipping native compilation."
fi

AAPT2="$BT/aapt2"
D8="$BT/d8"
ZIPALIGN="$BT/zipalign"
APKSIGNER="$BT/apksigner"

"$AAPT2" link -I "$ANDROID_JAR" --manifest "$ROOT/AndroidManifest.xml" -R "$OUT/res.zip" -A "$ROOT/assets" -o "$OUT/base.apk"

SRCS=$(find "$ROOT/src" -name "*.java")
javac --release 8 -cp "$ANDROID_JAR:$ROOT/libs/*" -d "$OUT/classes" $SRCS

cd "$OUT/classes"
CLASSES=$(find . -name "*.class")
"$D8" --lib "$ANDROID_JAR" --min-api 29 --output "$OUT/dex" $CLASSES "$ROOT"/libs/*.jar

cd "$OUT/dex"
jar uf "$OUT/base.apk" *.dex

mkdir -p "$OUT/probe" "$OUT/probedex"
javac --release 8 -cp "$ANDROID_JAR" -d "$OUT/probe" "$ROOT/probe/ProbeMain.java"
PROBE_CLASS=$(find "$OUT/probe" -name "ProbeMain.class")
"$D8" --lib "$ANDROID_JAR" --min-api 29 --output "$OUT/probedex" "$PROBE_CLASS"
cp "$OUT/probedex/classes.dex" "$ROOT/assets/probe.dex"

cd "$ROOT"
"$AAPT2" link -I "$ANDROID_JAR" --manifest "$ROOT/AndroidManifest.xml" -R "$OUT/res.zip" -A "$ROOT/assets" -o "$OUT/base2.apk"
cd "$OUT/dex"
jar uf "$OUT/base2.apk" *.dex
mv "$OUT/base2.apk" "$OUT/base.apk"

if [ -f "$OUT/lib/arm64-v8a/liblsprivilege.so" ]; then
    ( cd "$OUT" && jar uf "$OUT/base.apk" lib/arm64-v8a/liblsprivilege.so lib/arm64-v8a/librootd.so )
else
    echo "Warning: temp-root native libraries are missing from this APK."
fi

"$ZIPALIGN" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"

KS="$ROOT/debug.keystore"
if [ ! -f "$KS" ]; then
    keytool -genkeypair -keystore "$KS" -storepass android -alias gsiboot -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=GsiBoot" >/dev/null 2>&1
fi

"$APKSIGNER" sign --ks "$KS" --ks-pass pass:android --ks-key-alias gsiboot --key-pass pass:android --out "$ROOT/GsiBoot.apk" "$OUT/aligned.apk"
echo "Built $ROOT/GsiBoot.apk"
