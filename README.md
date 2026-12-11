# GsiBoot

GsiBoot by Kotlin runs an Android Generic System Image (GSI) as a userspace guest on a running Android host. Running it requires an ARM64 Android device with an existing root shell and a GSI you provide. Both ext4 and EROFS system images are supported (plain or Android sparse).

## Build on Windows

Install JDK 17, Android SDK Platform 34 or later, Android SDK Build Tools, and an Android NDK under the SDK's `ndk` directory. Put the JDK tools on PATH. The build looks for the SDK in `ANDROID_HOME` or `%LOCALAPPDATA%\Android\Sdk`.

```powershell
powershell -File build.ps1
```

## Build on macOS

Install JDK 17, Android SDK Platform 34 or later, Android SDK Build Tools, and an Android NDK under the SDK's `ndk` directory. Make sure JDK tools are on your PATH and `ANDROID_HOME` is set (defaults to `~/Library/Android/sdk`).

```bash
chmod +x build.sh
./build.sh
```

## Build on Linux

Install JDK 17, Android SDK Platform 34 or later, Android SDK Build Tools, and an Android NDK under the SDK's `ndk` directory. Make sure JDK tools are on your PATH and `ANDROID_HOME` is set (defaults to `~/Android/Sdk`).

```bash
chmod +x build_linux.sh
./build_linux.sh
```

The scripts compile the Java and ARM64 native code, package the runtime assets, and create a locally debug-signed `GsiBoot.apk`.

## Demo

One UI 9 (Android 17) running as a guest via GsiBoot on a Poco X6 Pro:

<p align="center">
  <img src="docs/demo-oneui-home.jpg" alt="One UI 9 home screen running via GsiBoot" width="45%">
  &nbsp;
  <img src="docs/demo-oneui9-about.jpg" alt="One UI 9 software info showing Android 17" width="45%">
</p>

## Credit

If you use GsiBoot in something you publish, credit **GsiBoot by Kotlin**, link back to the original project, keep existing credit lines, and describe your changes when sharing a modified version.

Discord of GsiBoot by Kotlin: https://discord.gg/aMghYBNyU4

OneLineage: https://github.com/WeWaffles/OneLineage

NOT MADE BY ME THIS IS A REUPLOAD TO GITHUB
