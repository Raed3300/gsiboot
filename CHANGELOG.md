# Changelog

## 0.7 — 2026-12-14

### Boot profiles and storage

- **Boot profiles** save the whole guest setup — system image, userdata, fixes, root method, media sharing, SELinux mode, timeout and partition size — as one named profile. Load, update or delete them from the Boot page. The configuration that boots is saved automatically as **Last boot**, and a profile is marked successful when the guest reaches its home screen.
- **Storage manager** on the Library page shows free space, stored size, unfinished transfers, and every image, userdata partition and backup with its size and date. Images and userdata can be selected, backed up, restored or deleted in place.
- Userdata backups are compressed `.tgz` archives inside the image store; **Import…** accepts one from the file picker. **Clean temp files** removes `.part` files and the app cache without touching finished images.

### Guest app, root daemon and SELinux

- The guest copy of GsiBoot now detects that it is running inside a guest and shows a three-page guest UI: **Guest**, **Root** and **Settings**, with a large **Return to host** button. Return enters the host mount namespace through `/proc/1/root` and runs the host's `gsi_return.sh`.
- A guest-side `gsiboot-rootd` runs as root and starts before the guest zygote. It authenticates the GsiBoot app by its data-directory uid and additional apps through an allowlist stored at `/data/local/tmp/gsiboot-rootd.allow`; a small `su` client is installed at `/system/xbin/su` (unless the Magisk overlay provides one).
- The **Root** tab lists installed guest apps (user or all), grants or revokes root per app, and shows the daemon log and a root test.
- The daemon takes `u:r:kernel:s0` while SELinux is permissive. With the host **SELinux permissive** option off, SELinux is raised to enforcing after the daemon starts; the return path restores the host's recorded mode exactly.

### Appearance

- New **App theme** switch: **Material 3** (wallpaper colours, expressive shapes) or **MiuiX** (HyperOS blue accent, flatter cards, fixed rounded buttons, calmer motion). The choice is persisted and applies to the host and guest copy.

### Build and tests

- `gsiboot-rootd` and `gsisu` are built as standalone ARM64 executables. Desktop tests now cover boot-profile summaries and storage listing, for 32 checks.
- Version code 9; still signed with the same project key so 0.7 installs over 0.6.

## 0.6 — 2026-12-13

### Downloads and catalog

- Catalog entries can publish `size`, `sha256`, `date`, `variant`, `arch`, `notes` and multiple `urls` (mirrors). Downloads are rejected when the size or digest does not match; entries without a digest are marked **unverified**.
- Free space in the app cache and the image store is checked before a download starts, with a readable “need X, have Y” error.
- Downloads run in a foreground service with a notification, progress and a **Cancel** action. Interrupted transfers resume with HTTP Range; the artifact is cached, hashed, then extracted and deleted.
- Mirror URLs are tried in order, and catalog sources are refreshed with ETag/Last-Modified caching. A source URL is fetched and validated before it is stored.
- The catalog has a search field (Android version, variant, arch, source, notes), a **Verified only** filter, source enable/disable switches, and richer metadata rows.

### Images, boot and recovery

- Library uploads now accept `.7z` as well as `.img`, `.raw`, `.xz`, `.gz`, `.zip` and `.tar`.
- Image metadata (ext4/EROFS, size) is remembered for downloads and imports, and **Verify** runs `e2fsck -fn` (or `fsck.erofs` when available) on the selected image.
- The **Boot guest** button opens a pre-boot checklist: root, system image, userdata, BusyBox, temporary-root socket, kernel profile, SELinux, storage and battery.
- The activity log can be copied, shared, or exported as a diagnostics zip with `report.txt`, `activity.log` and `config.txt`; `last-boot.log` is kept in app storage.

### Root, setup and UI

- Root backend detection reports Magisk, KernelSU, APatch, `su` or the LSPrivilege temporary root. **Test root** prints `id`, SELinux and the temporary-socket state.
- A temporary-root socket that dies falls back to `su` in Automatic mode and logs the fallback; Temporary-only mode fails instead.
- Root manager label now covers Magisk/KernelSU/APatch. Shizuku is clearly labelled optional and cannot replace root.
- First-run setup guide, per-page scroll memory, tablet/landscape width cap, and an in-app GitHub release update check.
- Accessibility labels for the selectors, catalog search and activity log.

### Build and release

- Stable project signing key (`debug.keystore`, the same key as 0.5) so 0.6 installs as an upgrade, plus `GsiBoot.apk.sha256` and desktop tests via `./test.sh`. Override with `GSIBOOT_KEYSTORE*`.
- Build scripts refuse build-tools older than 35, where D8 fails on Commons Compress 1.28.

## 0.5 — 2026-12-12

- GSI catalog backed by gsi-sources, custom source URLs/local JSON, BusyBox download and staging, Settings root method and Shizuku panel.
- Recursive xz/gzip/zip/tar extraction, sparse expansion and top-level 7z support.
- MIT notice for the temporary-root integration; release 0.5.

## 0.4

- Temporary root via the vendored LSPrivilege backend and the authenticated `rootd` socket.

## Earlier

- Userspace GSI boot, private userdata, file overlays, patch library and profiles.
