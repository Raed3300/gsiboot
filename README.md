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

Running it requires an ARM64 Android device, Magisk/KernelSU/APatch/`su` **or** the built-in temporary root, and a GSI image (download one in the Catalog or provide your own).

Install via Obtainium: https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Raed3300/gsiboot

## Highlights

- **Nothing is flashed** — the guest is assembled from loop devices and temporary mounts, and a reboot always returns to the host.
- **Private guest userdata** — apps, accounts and settings live in a separate image file.
- **ext4 and EROFS** — system images are accepted plain, Android sparse, or inside `.xz`, `.gz`, `.zip`, `.tar` and `.7z` containers.
- **Boot profiles** — save the image, userdata, fixes, root method, SELinux mode and timeouts together, then switch an entire guest configuration in one tap.
- **Guest app with return and root** — the guest copy of GsiBoot has a **Return to host** button, a **Root** tab that grants or revokes root per guest app, and a standalone root daemon.
- **Storage manager** — see images, userdata partitions and backups with size and date; create compressed userdata backups, restore or delete them, and clean unfinished transfers.
- **Custom patches** — enable only the fixes your GSI needs, save the selection as a patch profile, and export/import profiles as a file to share them.
- **Automatic fallback** — if the guest does not come up in time, GsiBoot restores the host automatically.
- **GSI catalog** — browse, search and download system images directly on the phone from the official gsi-sources list or your own `sources.json`, with mirrors, ETag caching and optional SHA-256 verification.
- **Safe downloads** — free space is checked before starting, downloads resume with HTTP Range, run in a foreground service and can be cancelled. The library also verifies ext4 images with `e2fsck -fn`.
- **Pre-boot checklist** — root, kernel profile, image, userdata, BusyBox, SELinux, storage and battery are checked before the screen goes black.
- **Diagnostics** — copy or share the activity log, or export a zip with the log, kernel, root backend, image list and config.
- **Two root modes** — use Magisk/KernelSU/APatch/`su`, or grant GsiBoot temporary root with the bundled LSPrivilege exploit. Choose the mode in Settings.
- **Two looks** — choose **Material 3** or **MiuiX** in Settings. Material 3 follows wallpaper colours and expressive shapes; MiuiX uses the HyperOS blue accent and flatter cards.

## Demo

One UI 9 (Android 17) running as a guest via GsiBoot on a Poco X6 Pro:

<p align="center">
  <img src="docs/demo-oneui-home.jpg" alt="One UI 9 home screen running via GsiBoot" width="44%">
  &nbsp;
  <img src="docs/demo-oneui9-about.jpg" alt="One UI 9 software info showing Android 17" width="44%">
</p>

## Requirements

- ARM64 Android device. Boot with a KernelSU/APatch root shell, or use the built-in temporary root on supported kernels (see below).
- JDK 17, Android SDK Platform 34 or later, Android SDK Build Tools 35.0.0 or later (older D8 versions fail on the bundled Commons Compress), and an Android NDK under the SDK's `ndk` directory.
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
- GsiBoot downloads a static ARM64 BusyBox from the `busybox-static` project on
  first use. It supplies `losetup`, `nsenter`, `mke2fs` and the other applets the
  guest scripts need when no KernelSU/APatch manager is installed. Without a
  manager, `resetprop` is still unavailable, so some Android-version spoofing
  fixes may be skipped.

The temporary-root integration (`rootd` and the app-side handoff) is MIT
licensed; see `LICENSE-MIT`. The native exploit backend is vendored from
LSPrivilege under Apache-2.0; see `third_party/lsprivilege/` and
`THIRD_PARTY_NOTICES.md`.

## GSI catalog

The **Catalog** page downloads system images on the phone. The default source is
the [gsi-sources](https://github.com/Raed3300/gsi-sources) repository; the app
reads its `sources.json` and shows every listed GSI with its Android version and
format.

- `.img` and Android sparse images are streamed directly.
- `.xz`, `.gz`, `.zip`, `.tar` and `.7z` archives are unpacked on the device
  (7z uses Apache Commons Compress). Layers are peeled recursively, so a
  `system.img.xz` inside a zip or a `.tar.xz` is found automatically.
- The Library upload accepts `.img`, `.raw`, `.xz`, `.gz`, `.zip`, `.tar` and `.7z`
  files; all of them go through the same extractor.
- Add another source with **Add source URL…** (it is fetched and validated before
  it is stored), or import a local `sources.json` with **Import sources.json…**.
  Custom sources can be disabled or removed again.
- Search the catalog by Android version, variant, architecture, source or notes,
  and optionally show only entries with a published SHA-256.

`Sources.Entry` understands these optional fields, so a source can publish
integrity data and usable metadata:

```json
{
  "name": "PixelOS",
  "version": "17",
  "android": "Android 17",
  "variant": "GAPPS",
  "arch": "arm64-ab",
  "date": "2026-12-07",
  "format": "xz",
  "url": "https://example.invalid/PixelOS-17.img.xz",
  "urls": ["https://mirror.example.invalid/PixelOS-17.img.xz"],
  "size": 2147483648,
  "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
  "notes": "official"
}
```

If `sha256` or `size` is present, the download is rejected when the artifact does
not match. Entries without them are marked **unverified** in the catalog.

Downloads are cached first so they can resume after an interruption, are hashed
before extraction, and run in a foreground service with a cancel action. Free
space in the app cache and the image store is checked before the transfer
starts. The final image goes to GsiBoot's private image store; your phone's
system partition is never written.

## Settings

The **Settings** page lets you:

- Choose **Automatic**, **Root manager (`su`)** (Magisk, KernelSU or APatch) or
  **LSPrivilege temporary root** as the root method, and run **Test root** to see
  `id`, SELinux and which backend answered.
- Download or reinstall the static ARM64 **BusyBox** used by the guest scripts.
- Install, open or configure **Shizuku**. Shizuku is explicitly optional tooling:
  it does not grant root and cannot boot the guest.
- Check for updates against the GitHub releases page (the app never downloads or
  installs an APK by itself) and replay the first-run setup guide.
- Pick **Material 3** or **MiuiX** as the app theme.
- Turn **SELinux permissive** off to let the guest root daemon take
  `u:r:kernel:s0` and then raise SELinux to enforcing; on restores the host's
  original mode. Enforcing is opt-in: a guest without its own policy can lose
  some services, so return to the host and turn permissive back on if it does
  not boot.

## Boot profiles and storage

The **Boot** page saves the whole configuration as a named boot profile: system
image, userdata, fixes, root method, media sharing, SELinux mode, boot timeout
and partition size. **Last boot** is written automatically before every launch,
and a profile is marked successful once the guest reaches its home screen.

The **Library** page lists every image, userdata partition and backup with size
and date. Select an entry to use it, create compressed userdata backups,
restore or delete them, and use **Clean temp files** to remove `.part` files and
the app cache.

## Guest app

The same APK is installed inside the guest. It detects the guest session and
shows a three-page UI:

- **Guest** — session state and a **Return to host** button.
- **Root** — the guest root daemon, per-app grants, a root test and its log.
- **Settings** — theme, version, diagnostics and another return button.

The daemon starts before the guest zygote and listens on
`/data/local/tmp/gsiboot-rootd.sock`. Grants live in
`/data/local/tmp/gsiboot-rootd.allow`; a small `su` client is installed at
`/system/xbin/su` unless the Magisk overlay is active. If the host option is off,
SELinux is raised to enforcing after the daemon has taken `u:r:kernel:s0`.

## Build

The build looks for the SDK in `ANDROID_HOME`, falling back to the platform default.

| Platform | Command | Default SDK path |
| --- | --- | --- |
| Windows | `powershell -File build.ps1` | `%LOCALAPPDATA%\Android\Sdk` |
| macOS | `chmod +x build.sh && ./build.sh` | `~/Library/Android/sdk` |
| Linux | `chmod +x build_linux.sh && ./build_linux.sh` | `~/Android/Sdk` |

The scripts compile the Java and ARM64 native code, package the runtime assets and app icon, and create `GsiBoot.apk` signed with the stable project key (`debug.keystore`, password `android`). This is the same key that signed 0.5, so 0.7 installs as an upgrade over an existing copy. The checked-in key is an identity, not a secret. Set `GSIBOOT_KEYSTORE`, `GSIBOOT_KEYSTORE_PASS` and `GSIBOOT_KEY_ALIAS` to sign with your own key. The build also writes `GsiBoot.apk.sha256` and refuses build-tools older than 35.

Run `./test.sh` for the desktop tests (names, archive extraction and magic detection).

## Custom patches

The **Fixes** page lists the available patches. Select what your GSI needs, then use **Save current…** to keep it as a named profile. **Export to file…** writes all profiles to `gsiboot-patches.txt`; **Import from file…** adds the profiles from such a file, so a patch set can be moved between devices or shared.

## Credit

If you use GsiBoot in something you publish, credit **GsiBoot by Kotlin**, link back to the original project, keep existing credit lines, and describe your changes when sharing a modified version.

Discord of GsiBoot by Kotlin: https://discord.gg/aMghYBNyU4

OneLineage: https://github.com/WeWaffles/OneLineage

Temporary-root integration: MIT (`LICENSE-MIT`). Temporary-root exploit backend:
[LSPrivilege](https://github.com/LSPosed/LSPrivilege) (Apache-2.0); BusyBox is
downloaded at runtime from
[busybox-static](https://github.com/ricklou2/busybox-static) (GPL-2.0). See
`THIRD_PARTY_NOTICES.md` for all credits.

## Safety and recovery

- The **Boot** button opens a pre-boot checklist instead of asking for a blind
  confirmation. Fatal items (root, image, userdata, BusyBox, kernel profile) are
  called out, while low battery, storage and SELinux are warnings.
- Temporary root leaves SELinux permissive until a full reboot. The checklist and
  Settings repeat that warning; reboot when you are done.
- If the temporary-root socket dies, Automatic mode falls back to `su` and logs
  the fallback. Temporary-only mode stops with an error instead of silently using
  another backend.
- **Diagnostics** exports `report.txt`, `activity.log` and `config.txt` to a zip.
  The report includes the kernel, root backend, SELinux, image list and storage.

## Changelog

### 0.7

- Named boot profiles (image, userdata, fixes, root method, SELinux mode,
  timeouts) with automatic **Last boot** and success marking.
- Storage manager with image/userdata/backup listing, compressed userdata
  backups, restore/import/delete and temp cleanup.
- Guest UI with **Return to host**, per-app root grants and a standalone guest
  root daemon; SELinux can end the session enforcing with the daemon in
  `u:r:kernel:s0`.
- Material 3 / MiuiX theme switch.

### 0.6

- Verified catalog downloads (`sha256`/`size`), free-space checks, resumable
  HTTP Range downloads, foreground download service with cancel, and mirror URLs.
- Pre-boot checklist, copy/share log, diagnostics zip and a rolling last-boot log.
- Library accepts 7z uploads, shows image metadata and verifies ext4 images.
- Catalog search/filter, enabled/disabled sources, ETag caching and source
  validation before adding.
- Root backend detection (Magisk/KernelSU/APatch/temporary), socket-fallback
  warnings and a Test root action.
- First-run setup guide, per-page scroll memory, tablet/landscape width cap and
  an in-app update check.
- Stable project signing key (the same key as 0.5), `GsiBoot.apk.sha256`, desktop
  tests and an early build-tools version check.

## Continuation

This repository is a continuation of **GsiBoot by Kotlin**. The original
project, credits and Discord community remain with its author; this continuation
keeps the existing credit lines and documents its changes.

## Feedback

I need testers and feedback for app
