# Third-party notices

GsiBoot is licensed under the Apache License 2.0 (see `LICENSE`).

## LSPrivilege

The temporary-root feature vendors the native backend of **LSPrivilege**:
<https://github.com/LSPosed/LSPrivilege>

- Copyright: LSPrivilege contributors
- License: Apache License 2.0
- Vendored commit: `ca9ff828009997a5454f426820ade5e201e01433`
- License text: `third_party/lsprivilege/LICENSE`
- Local changes and provenance: `third_party/lsprivilege/README.md`

LSPrivilege is based on the following projects, as credited by its authors:

- **NebuSec/CyberMeowfia** — <https://github.com/NebuSec/CyberMeowfia>
  (Apache-2.0)
- **JoinChang/ghostlock-oneplus** — <https://github.com/JoinChang/ghostlock-oneplus>
  (no open-source license file was published with that repository; its README
  describes the code as being for authorized security research and educational
  purposes only)
- **x-spy/CVE-2026-43499-popsicle** — <https://github.com/x-spy/CVE-2026-43499-popsicle>
  (no license file was published with that repository)

These attributions are inherited from LSPrivilege's own README. GsiBoot ships
the LSPrivilege code under LSPrivilege's Apache-2.0 grant and does not add any
additional restrictions.

## GsiBoot temporary-root integration (MIT)

The GsiBoot-specific temporary-root integration — `native/rootd.c`,
`src/com/gsiboot/TempRoot.java`, and the `GSIBOOT_ROOTD*` handoff patch in
`third_party/lsprivilege/src/core/attack/ops.cpp` — is provided under the MIT
License. The full text is in `LICENSE-MIT` and reproduced here:

```text
MIT License

Copyright (c) 2026 GsiBoot contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## BusyBox (downloaded at runtime, not bundled)

GsiBoot can download a static ARM64 **BusyBox** binary from
<https://github.com/ricklou2/busybox-static> when no root manager supplies one.
BusyBox is licensed under **GNU GPL version 2**. The binary is downloaded by
the user at runtime and is not included in this repository or the APK. Its
source and build scripts are available from that project and from
<https://busybox.net/>.

## Apache Commons Compress

The GSI catalog uses **Apache Commons Compress** to read `.7z` archives.

- Upstream: <https://commons.apache.org/proper/commons-compress/>
- License: Apache License 2.0
- Bundled file: `libs/commons-compress-1.28.0.jar`

It depends on two more Apache Commons libraries, also bundled under
Apache-2.0:

- **Apache Commons IO** — <https://commons.apache.org/proper/commons-io/>,
  `libs/commons-io-2.20.0.jar`
- **Apache Commons Lang** — <https://commons.apache.org/proper/commons-lang/>,
  `libs/commons-lang3-3.18.0.jar`

## XZ for Java

`.xz` images and LZMA-compressed 7z entries use **XZ for Java**.

- Upstream: <https://tukaani.org/xz/java.html>
- License: Public Domain
- Bundled file: `libs/xz-1.10.jar`
