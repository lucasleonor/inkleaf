# render-crengine — Native-Dependency-Provenance

The EPUB reflow engine **crengine-ng** (phase 1b) plus the ~10 native
libraries it needs as build inputs (phase 1a). **All sources listed here
were cross-compiled on 2026-06-07 for Android `arm64-v8a`
(`aarch64-linux-android`, `ANDROID_PLATFORM=android-21`,
`ANDROID_STL=c++_static`)** and land in the same prefix
`native/prefix/aarch64-linux-android/`.

## Build-Setup

- **Recipe:** reproduces the LxReader `thirdparty-bldtool`
  (`gitlab.com/coolreader-ng/lxreader`, GPL-3.0) — see
  `native/thirdparty/thirdparty-bldtool/`. Versions, build flags and the
  build order are taken 1:1 from this tool.
- **NDK:** Android NDK `28.2.13676358` (LxReader uses r27; a newer NDK
  builds all deps without errors).
- **CMake:** Android-SDK-CMake `3.22.1`, toolchain
  `$NDK/build/cmake/android.toolchain.cmake`.
- **CFLAGS:** `-fPIC -DPIC -g0 -O2` (PIC for later linking into a `.so`).
- **Output-Prefix:** `native/prefix/aarch64-linux-android/`
  (`lib/*.a` + `include/`).
- **fontconfig:** deliberately NOT built (crengine-ng is built with
  `-DUSE_FONTCONFIG=OFF`). No ICU.

### Build order (circular freetype↔harfbuzz dependency)

```
zlib → libpng → libjpeg-turbo → libwebp → freetype-stage0 (without harfbuzz)
     → harfbuzz (with FreeType / hb-ft) → freetype (final, with harfbuzz)
     → fribidi → libunibreak → utf8proc → zstd
```

`freetype-stage0` builds FreeType without HarfBuzz so that HarfBuzz can link
against it; afterwards FreeType is built final with HarfBuzz support.

### Reproducing

```bash
cd native/thirdparty/thirdparty-bldtool
# make.conf points at the local NDK/SDK (see file)
./build.sh aarch64-linux-android zlib
./build.sh aarch64-linux-android libpng libjpeg-turbo libwebp \
    freetype-stage0 harfbuzz freetype fribidi libunibreak utf8proc zstd
```

## Sources

| Name | Version | Upstream-URL | License (SPDX) | Static-Lib(s) |
|------|---------|--------------|----------------|---------------|
| zlib | 1.3.1 | https://github.com/madler/zlib/releases/tag/v1.3.1 | `Zlib` | `libz.a` |
| libpng | 1.6.50 | https://sourceforge.net/projects/libpng/files/libpng16/1.6.50/ | `Libpng` | `libpng.a`, `libpng16.a` |
| libjpeg-turbo | 3.1.2 | https://github.com/libjpeg-turbo/libjpeg-turbo/releases/tag/3.1.2 | `IJG AND BSD-3-Clause AND Zlib` | `libjpeg.a`, `libturbojpeg.a` |
| libwebp | 1.6.0 | https://storage.googleapis.com/downloads.webmproject.org/releases/webp/index.html | `BSD-3-Clause` | `libwebp.a`, `libwebpdecoder.a`, `libwebpdemux.a`, `libwebpmux.a`, `libsharpyuv.a`, `libcpufeatures-webp.a` |
| freetype | 2.14.1 | https://download.savannah.gnu.org/releases/freetype/ | `FTL OR GPL-2.0-or-later` | `libfreetype.a` |
| harfbuzz | 12.1.0 | https://github.com/harfbuzz/harfbuzz/releases/tag/12.1.0 | `MIT` | `libharfbuzz.a` |
| fribidi | 1.0.16 | https://github.com/fribidi/fribidi/releases/tag/v1.0.16 | `LGPL-2.1-or-later` | `libfribidi.a` |
| libunibreak | 6.1 | https://github.com/adah1972/libunibreak/releases/tag/libunibreak_6_1 | `Zlib` | `libunibreak.a`, `liblinebreak.a` |
| utf8proc | 2.11.0 | https://github.com/JuliaStrings/utf8proc/releases/tag/v2.11.0 | `MIT` | `libutf8proc.a` |
| zstd | 1.5.7 | https://github.com/facebook/zstd/releases/tag/v1.5.7 | `BSD-3-Clause OR GPL-2.0-only` | `libzstd.a` |

### Build adjustments compared to the LxReader recipe

- **zlib-URL:** `www.zlib.net` rotates older releases out of the root (1.3.1 → 404).
  Instead, the byte-identical GitHub release asset is downloaded
  (verified via the recipe's SHA512 checksum). See
  `thirdparty/thirdparty-bldtool/repo/zlib.meta.sh`.

## Engine: crengine-ng (Phase 1b)

The EPUB reflow engine itself, built **against** the dependency prefix above and
installed **into** the same prefix (so that `find_package(crengine-ng CONFIG)`
resolves in phase 1c).

| Name | Pinned Commit | Upstream-URL | License (SPDX) | Build-Date | Static-Lib |
|------|---------------|--------------|----------------|------------|------------|
| crengine-ng | `ec57cc1` (`ec57cc1d16c47237c10ac6f3cfa491791e23a952`) | https://gitlab.com/coolreader-ng/crengine-ng | `GPL-2.0-or-later` | 2026-06-07 | `libcrengine-ng.a` |

- **Recipe:** reproduces LxReader's `tools/crengine-ng-build/build-all.sh`
  (`gitlab.com/coolreader-ng/lxreader`, GPL-3.0), reduced to a single ABI (arm64-v8a).
  Build script: `native/build-crengine.sh`.
- **Decisive Flag `-DUSE_FONTCONFIG=OFF`** — there is no fontconfig on Android;
  fonts are registered app-side later. Likewise `-DCRE_BUILD_SHARED=OFF`,
  `-DCRE_BUILD_STATIC=ON`, `-DUSE_FONTCONFIG=OFF`,
  `-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` (16-KB-page devices),
  `-DWITH_LIBJXL=OFF` (libjxl not built). All other `WITH_*` enabled
  (freetype, harfbuzz, fribidi, libunibreak, png, jpeg, webp, utf8proc, zlib,
  zstd) — against the prefix via `-DCMAKE_FIND_ROOT_PATH=<prefix>`.
- **No patch needed:** the LxReader patch `0.9.13-account-find-root-path.patch`
  (CMAKE_FIND_ROOT_PATH → interface link dirs) is already merged upstream in the
  pinned commit `ec57cc1`.
- **Host-CMake-Workaround:** the bundled SDK CMake `3.22.1` does not yet honor
  `CMAKE_REQUIRED_LINK_DIRECTORIES` in `CHECK_INCLUDE_FILE` (added to the check
  modules only in CMake 3.31, which LxReader uses). WebPConfig exports its libs
  as bare names (`webp;webpdecoder;…`), so the `hb-ft.h` feature test links them
  as `-lwebp` without a search path and fails. Fix: the prefix `lib/` is put on
  the linker search path globally (`-DCMAKE_LIBRARY_PATH` +
  `-DCMAKE_EXE_LINKER_FLAGS=-L…`) — no crengine-ng source change.

### Reproducing (crengine-ng)

```bash
cd native
./build-crengine.sh    # clones the pin, configures, builds crengine-ng_static, installs into the prefix
```

## Integrity-Verification (2026-06-07)

- All archives are `elf64-littleaarch64` (arm64-v8a).
- `libharfbuzz.a` exports the FreeType integration (`hb_ft_font_create`,
  `hb_ft_face_create`) — `hb-ft` is present.
- `libfreetype.a` references HarfBuzz symbols (`hb_buffer_*`) — the final
  FreeType stage is correctly built with HarfBuzz (auto-hinting via HarfBuzz).
- `libcrengine-ng.a` is `elf64-littleaarch64`, contains the crengine symbols
  (`LVDocView`, `LVFileParserBase` etc.) and installs the CMake package
  `lib/cmake/crengine-ng/` with the imported target
  `crengine-ng::crengine-ng_static` → `find_package(crengine-ng CONFIG)` resolves.

## Risk-Register

- **freetype** is dual-licensed `FTL OR GPL-2.0-or-later`. The overall app is
  already **AGPL-3.0-or-later** (MuPDF), so GPL compatibility is given.
- **zstd** and **libjpeg-turbo** are also dual/multi-part licensed; all
  parts are permissive or GPL-2.0-compatible and thus AGPL-compatible.
- **crengine-ng** is `GPL-2.0-or-later`. The overall app is already
  **AGPL-3.0-or-later** (MuPDF) — GPL-2.0-or-later is upward-compatible with
  GPL-3.0/AGPL-3.0. Every distribution discloses the source code
  (`build-crengine.sh` pins the exact commit).
- No NonCommercial-, gated- or ToS-only sources.

## Phase 1c — JNI-Bridge + Test-Assets

The JNI-bridge code (`src/main/cpp/`) and the test assets:

| Source | URL | License | Use |
|--------|-----|---------|-----|
| **LxReader** (`jnigraphicslib.cpp/.h`, `lvcolordrawbufex.cpp/.h`) | https://gitlab.com/coolreader-ng/lxreader | GPL-3.0-or-later | Bitmap-Lock + BGRX→RGBA conversion, taken over 1:1 (based on CoolReader, Vadim Lopatin). `cr3_bridge.cpp` is our own code, adapting their patterns. |
| **sample.epub** (`src/androidTest/assets/`) | — | own test fixture (copy from `render-core`) | Reflow-Render-Gate. |

- **LxReader** is `GPL-3.0-or-later` — the overall app is already
  **AGPL-3.0-or-later**, so compatible. `cr3_bridge.cpp` carries an
  AGPL header.

## Phase 8 — Bundled Reading Fonts + DE/EN-Hyphenation

These assets are **bundled into the app release** (`app/src/main/assets/`) and
additionally mirrored into the render-crengine instrumented-test assets
(`render-crengine/src/androidTest/assets/`). At runtime
`CrengineNative.nativeInit` registers each font (by FreeType family name) and
loads the extracted hyphenation-pattern directory via `HyphMan::initDictionaries`.

### Reading Fonts (`assets/fonts/`)

| Name | Family name (registered) | Version | Upstream-URL | License (SPDX) | Capture-Date |
|------|--------------------------|---------|--------------|----------------|--------------|
| **DejaVu Sans** | `DejaVu Sans` | 2.37 | https://dejavu-fonts.github.io | `Bitstream-Vera` (+ public-domain extensions, permissive, no copyleft) | 2026-06-07 |
| **Literata** | `Literata` | 3.103 (variable: `opsz` 7–72, `wght` 200–900, default 12/400) | https://github.com/google/fonts/tree/main/ofl/literata (`Literata[opsz,wght].ttf`) | `OFL-1.1` | 2026-06-07 |
| **Bitter** | `Bitter` | 3.021 (static Regular, Latin subset via Fontsource build from Google Fonts) | https://github.com/google/fonts/tree/main/ofl/bitter · https://cdn.jsdelivr.net/fontsource/fonts/bitter@latest/latin-400-normal.ttf | `OFL-1.1` | 2026-06-07 |

- **Cap/Volume:** DejaVuSans.ttf 741 KB · Literata.ttf 932 KB · Bitter.ttf 43 KB.
- **Filter:** no post-processing — the TTFs are bundled unchanged.
  Glyph coverage for German umlauts (a/o/u with diaeresis, their capitals and
  sharp s), accents and typographic quotes/dashes verified for all three.
- **Full OFL text** of the two OFL fonts is included at:
  `app/src/main/assets/fonts/licenses/Literata-OFL.txt`,
  `app/src/main/assets/fonts/licenses/Bitter-OFL.txt` (OFL-1.1 requires delivery).
- **Family-name note:** crengine-ng selects the font by **exact** match of the
  registered FreeType `family_name`. The decisive value is therefore
  `"DejaVu Sans"` (with a space), not `"DejaVuSans"`. SSOT of the family/asset
  mapping: `domain/render/NovelFont.kt` (`NovelFonts`).

### Hyphenation Patterns (`assets/hyph/`)

Real TeX pattern dictionaries from the **hyph-utf8 / TeX-Hyphenation** package,
converted to crengine-ng's `.pattern` format by crengine-ng's build (taken from
the crengine-ng prefix `share/crengine-ng/hyph/`, built from the pinned commit
`ec57cc1`, see above).

| Name | Language-Tag | Source | License (SPDX) | Capture-Date |
|------|--------------|--------|----------------|--------------|
| **hyph-de-1996.pattern** | `de` (reformed orthography 2006) | hyph-utf8 `patterns/tex/hyph-de-1996.tex` (https://github.com/hyphenation/tex-hyphen) via crengine-ng | `MIT` (documented in the file header) | 2026-06-07 |
| **hyph-en-us.pattern** | `en-US` | hyph-utf8 `patterns/tex/hyph-en-us.tex` (https://github.com/hyphenation/tex-hyphen) via crengine-ng | permissive/royalty-free (Knuth/Liang, copying/distribution with copyright notice allowed; documented in the file header) | 2026-06-07 |

- **Cap/Volume:** hyph-de-1996.pattern 974 KB · hyph-en-us.pattern 135 KB.
- **Filter:** taken over unchanged. Mapping `de`→`hyph-de-1996.pattern`,
  `en`→`hyph-en-us.pattern` in `render-crengine/.../ReflowCss.kt`; all other
  languages fall back to crengine-ng's generic `@algorithm` path.

### Phase-8-Risk-Note

- **DejaVu Sans** (Bitstream-Vera) and **Literata/Bitter** (OFL-1.1) are
  permissive and AGPL-compatible. OFL-1.1 requires delivery of the license text
  (fulfilled, see `assets/fonts/licenses/`) and forbids selling the font
  files on their own — both unproblematic for a bundled app.
- **hyph-de-1996** (MIT) and **hyph-en-us** (permissive, royalty-free) are
  GPL-/AGPL-compatible.
- No NonCommercial-, gated- or ToS-only sources. No AGPL-incompatible asset.

---
