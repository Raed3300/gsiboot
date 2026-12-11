# LSPrivilege (vendored)

This directory contains the native LSPrivilege exploit backend used by GsiBoot's
**Get temporary root** button.

- Upstream: <https://github.com/LSPosed/LSPrivilege>
- Vendored commit: `ca9ff828009997a5454f426820ade5e201e01433`
  (`profiles: add 6.6.98-android15-8-g8bbec8bf8976-ab14106085-4k`, 2026-12-06)
- License: Apache License 2.0 (see `LICENSE` in this directory)

## What was kept

`src/core` and `src/Makefile` are copied from upstream. The host-only unit tests
(`src/core/tests`) are not vendored; GsiBoot's build uses `SOURCES` to compile
the exploit binary directly.

## Local modifications

1. `src/core/kernel/constants.hpp`: `#undef PAGE_SIZE` before the namespace
   constant. NDK 27's libc headers define `PAGE_SIZE` as a macro, which collides
   with upstream's `lsprivilege::kernel::PAGE_SIZE`.
2. `src/core/attack/ops.cpp`: `write_root_script()` now checks the
   `GSIBOOT_ROOTD`, `GSIBOOT_ROOTD_SOCKET` and `GSIBOOT_ROOTD_UID` environment
   variables. When they are present, it writes a minimal handoff script that
   makes `rootd` executable and execs it, instead of the KernelSU/APatch
   late-load chain. Upstream behavior is unchanged when the variables are
   absent.
3. `src/SOURCES`: a plain list of the C++ translation units, used by the
   platform build scripts.

The exploit pipeline itself (W1/W2/W3) is unmodified.

## Upstream credits

LSPrivilege's README lists these projects as its basis:

- [NebuSec/CyberMeowfia](https://github.com/NebuSec/CyberMeowfia) (Apache-2.0)
- [JoinChang/ghostlock-oneplus](https://github.com/JoinChang/ghostlock-oneplus)
  (no open-source license file; described upstream as security research only)
- [x-spy/CVE-2026-43499-popsicle](https://github.com/x-spy/CVE-2026-43499-popsicle)
  (no license file)

Those notices are reproduced here and in the repository's
`THIRD_PARTY_NOTICES.md` so the LSPrivilege attribution trave