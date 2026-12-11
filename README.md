<p align="center">
  <img src="docs/icon.png" alt="GsiBoot icon" width="140" height="140">
</p>

<h1 align="center">GsiBoot</h1>

<p align="center">
  <strong>Run a full Android GSI beside your stock Android — nothing is flashed.</strong>
</p>

<p align="center">
  <a href="https://raed3300.github.io/gsiboot/"><img alt="Website" src="https://img.shields.io/badge/website-live-ef2b55.svg"></a>
  <a href="https://github.com/Raed3300/gsiboot/actions/workflows/build.yml"><img alt="Build" src="https://github.com/Raed3300/gsiboot/actions/workflows/build.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/license-Apache--2.0-blue.svg"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84.svg">
  <img alt="ARM64" src="https://img.shields.io/badge/ABI-arm64--v8a-lightgrey.svg">
</p>

> [!WARNING]
> **EXPERIMENTAL:** GsiBoot is enthusiast software under active development. Booting a guest GSI can fail, bootloop, hang or cause data loss depending on your device, kernel and image. Use a device you can recover, keep a backup, and read the source before running it. Nothing here is supported for daily use.

GsiBoot by Kotlin boots an Android Generic System Image (GSI) as a userspace guest on a running Android host. The guest gets its own system tree, data partition, APEX modules and runtime — while your real Android installation, data and partitions stay untouched.

**This repository is a continuation of GsiBoot by Kotlin.** The original project, name and credits remain with its author.

Running it requires an ARM64 Android device with an existing root shell and a GSI you provide.

## Highlights

- **Nothing is flashed** — the guest is assembled from loop devices and temporary mounts, and a reboot always returns to the host.
- **Private guest userdata** — apps, accounts and settings live in a separate image file.
- **ext4 and EROFS** — system images are accepted plain, gzip-compressed or Android sparse.
- **Custom patches** — enable only the fixes your GSI needs, save the selection as a profile, and export/import profiles as a file to share them.
- **Automatic fallback** — if the guest does not come up in time, GsiBoot restores the host automatically.

## Demo

One UI 9 (Android 17) running as a guest via GsiBoot on a Poco X6 Pro:

<p align="center">
  <img src="docs/demo-oneui-home.jpg" alt="One UI 9 home screen running via GsiBoot" width="44%">
  &nbsp;
  <img src="docs/demo-oneui9-about.jpg" alt="One UI 9 software info showing Android 17" width="44%">
</p>

## Requirements

- ARM64 Android device. Boot with a KernelSU/APatch root shell, or use the built-in temporary root on supported kernels (see below).
- JDK 17, Android SDK Platform 34 or later, Android SDK Build Tools, and an Android NDK under the SDK's `ndk` directory.
- A GSI system image you are allowed to use.

## Temporary root (no manager)

The **Boot** page has a **Get temporary root** button. It runs the bundled
[LSPrivilege](https://github.com/LSPosed/LSPrivilege) exploit (CVE-2026-43499)
and starts a root command daemon that only GsiBoot can use. No KernelSU/APatch
manager is installed, and root is gone after a reboot.

> [!WARNING]
> **Temporary root leaves SELinux permissive until a full reboot.** The exploit
> switches SELinux to permissive mode and does not restore enforcing mode
> afterwards. Reboot the device completely when you are done; that reboot also
> removes the temporary root.

- The kernel release (`uname -r`) must exactly match one of the profiles in
  `assets/profiles`. If it does not, the button reports the missing profile.
- The exploit sets SELinux permissive and it stays permissive until a full
  reboot. Do not use temporary root as a daily driver.
- Without a root manager, the guest scripts fall back to toybox instead of the
  KernelSU busybox, and `resetprop` is unavailable. Some Android-version spoofing
  fixes may therefore be skipped.

The native backend is vendored from LSPrivilege under Apache-2.0; see
`third_party/lsprivilege/` and `THIRD_PARTY_NOTICES.md`.

## Build

The build looks for the SDK in `ANDROID_HOME`, falling back to the platform default.

| Platform | Command | Default SDK path |
| --- | --- | --- |
| Windows | `powershell -File build.ps1` | `%LOCALAPPDATA%\Android\Sdk` |
| macOS | `chmod +x build.sh && ./build.sh` | `~/Library/Android/sdk` |
| Linux | `chmod +x build_linux.sh && ./build_linux.sh` | `~/Android/Sdk` |

The scripts compile the Java and ARM64 native code, package the runtime assets and app icon, and create a locally debug-signed `GsiBoot.apk`.

## Custom patches

The **Fixes** page lists the available patches. Select what your GSI needs, then use **Save current…** to keep it as a named profile. **Export to file…** writes all profiles to `gsiboot-patches.txt`; **Import from file…** adds the profiles from such a file, so a patch set can be moved between devices or shared.

## Credit

If you use GsiBoot in something you publish, credit **GsiBoot by Kotlin**, link back to the original project, keep existing credit lines, and describe your changes when sharing a modified version.

Discord of GsiBoot by Kotlin: https://discord.gg/aMghYBNyU4

OneLineage: https://github.com/WeWaffles/OneLineage

Temporary-root backend: [LSPrivilege](https://github.com/LSPosed/LSPrivilege)
(Apache-2.0); see `THIRD_PARTY_NOTICES.md` for its upstream credits.

## Continuation

This repository is a continuation of **GsiBoot by Kotlin**. The original
project, credits and Discord community remain with its author; this continuation
keeps the existing credit lines and documents its changes.
