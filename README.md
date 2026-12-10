# GsiBoot

GsiBoot by Kotlin runs an Android Generic System Image (GSI) as a userspace guest on a running Android host. Running it requires an ARM64 Android device with an existing root shell and a GSI you provide.

## Build on Windows

Install JDK 17, Android SDK Platform 34 or later, Android SDK Build Tools, and an Android NDK under the SDK's `ndk` directory. Put the JDK tools on PATH. The build looks for the SDK in `ANDROID_HOME` or `%LOCALAPPDATA%AndroidSdk`.

```powershell
powershell -File build.ps1
```

The script compiles the Java and ARM64 native code, packages the runtime assets, and creates a locally debug-signed `GsiBoot.apk`.

## Credit

If you use GsiBoot in something you publish, credit **GsiBoot by Kotlin**, link back to the original project, keep existing credit lines, and describe your changes when sharing a modified version.

Discord of GsiBoot by Kotlin: https://discord.gg/aMghYBNyU4

NOT MADE BY ME THIS IS A REUPLOAD TO GITHUB
