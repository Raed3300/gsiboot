# Bundled Java libraries

The no-Gradle build (`build.sh`, `build_linux.sh`, `build.ps1`) and the CI
workflow compile `src/` against every jar in this directory and merge them into
`classes.dex` with D8.

| File | Used for | License |
| --- | --- | --- |
| `commons-compress-1.28.0.jar` | Reading `.7z` GSI archives | Apache-2.0 |
| `commons-io-2.20.0.jar` | Commons Compress dependency | Apache-2.0 |
| `commons-lang3-3.18.0.jar` | Commons Compress dependency | Apache-2.0 |
| `xz-1.10.jar` | XZ (`.xz`) and LZMA decompression | Public Domain |

See `THIRD_PARTY_NOTICES.md` for upstream links and attribution.
