# Changelog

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
