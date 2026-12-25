# License scan: crengine-ng (phase-0 gate, 2nd candidate)

**Datum:** 2026-06-07
**Candidate:** crengine-ng (modernized crengine fork by Aleksey Chernov)
**Checked against:** project license **AGPL-3.0-or-later** (via MuPDF).
AGPL-3.0-or-later is only combinable with **GPL-2.0-OR-LATER** (or GPL-3-compatible / LGPL),
**not** with GPL-2.0-ONLY.

## Verdict: 🟢 GREEN

crengine-ng is **GPL-2.0-or-later** — both via the **repo-level license statement** (README,
authoritative) and via **consistent file headers** across the whole core render path.
It is therefore **compatible** with AGPL-3.0-or-later and is generally usable as an EPUB
reflow engine behind the render seam (Document/Viewer, phase 4).

> Contrast with the 1st candidate: the KOReader **crengine** fork was RED
> (repo-level GPL-2.0-**only** via README.TXT + COPYING). crengine-ng clarified the
> license to GPL-2.0-**or-later** — exactly the hypothesis suggested by the
> GPL-2.0-or-later header in `mdfmt.cpp` (origin crengine-ng).

## Source

- **Repo-URL:** https://gitlab.com/coolreader-ng/crengine-ng.git
- **Commit-SHA:** `ec57cc1d16c47237c10ac6f3cfa491791e23a952`
- **Clone:** `--depth 1` into `/tmp/crengine-ng-src` (read-only, **not** vendored)

## 1. Decisive evidence — repo-level license statement

`README.md`, section "License" (lines 127–129), **verbatim**:

> ## License
> This program is free software; you can redistribute it and/or modify it under the
> terms of the GNU General Public License as published by the Free Software Foundation;
> **either version 2 of the License, or (at your option) any later version.**

That is the decisive statement:

- **GPL version:** version 2 …
- **"or later" clause:** … **"or (at your option) any later version"** → explicitly
  **GPL-2.0-or-later**.
- **Core vs. thirdparty differentiated:** README section "Embedded third party
  components" (line 132) lists `thirdparty/` separately with its own GPLv2-compatible
  licenses (chmlib LGPL-2.1+, antiword GPL-2.0+, nanosvg ZLib, qimagescale, rfc6234-shas
  BSD-3, cmark-gfm BSD-2, MD4C MIT/Expat; also xxhash BSD-2, fc-lang FontConfig/MIT-like,
  libiconv fragments LGPLv2+).

> Note on the `LICENSE` file: it contains the **full text of GPL version 2** (standard
> GPLv2 text body, "Version 2, June 1991"). That is expected and **no** contradiction to the
> "or later" statement: the GPL boilerplate recommends including the GPLv2 full text and
> choosing "version 2 … or any later version" in the project statement.
> The effective license is determined by the project statement (README + file headers),
> not by the version number of the included license full text. (In the KOReader fork,
> exactly the "or later" clause was missing → only.)

`AUTHORS` identifies crengine-ng (Aleksey Chernov) as the continuation of CoolReader/crengine
(Vadim Lopatin among others).

## 2. Per-file header scan of the core render path

Layout: `crengine/include/` + `crengine/src/` (with subfolders `lvfont/`, `lvtinydom/`,
`lvstream/`, `lvxml/`, `lvdrawbuf/`, `lvimg/`, `encodings/`, `locale_data/`, `private/`).
This matches the find paths of `tools/crengine/scan-license.sh` (recursive over
both directories) — script reused unchanged.

**Scan result (`crengine/src` + `crengine/include`, all `.c/.cpp/.h/.hpp`):**

```
SUMMARY  or-later=335   only=0   unclear=261
```

- **`only=0`** — not a single GPL-2.0-only file in the core. That is the decisive
  difference from the RED candidate.
- **`or-later=335`** — gesamter eigentlicher crengine-ng-Code.
- **`unclear=261`** — **exclusively** bundled/generated third-party data, **no**
  core render code:
  - **258×** `src/locale_data/**` — orthography tables auto-generated from the
    **fontconfig fc-lang** database (FontConfig/MIT-like, README line 143).
  - **`src/xxhash.c` / `src/xxhash.h`** — xxHash, **BSD 2-Clause** (header in the file,
    README line 142).
  - **`src/mathml_operators.h`** — generated from Mozilla mathfont.properties, **MPL-2.0**
    (header in the file).

  These do not count towards the core verdict (third-party code with its own compatible
  license — analogous to `thirdparty/`, which the script path does not scan anyway).

### Sample — 6+ core render files (header uniformity confirmed)

All carry verbatim "… either version 2 of the License, or (at your option) any later
version.":

| File | Clause |
|---|---|
| `crengine/src/lvdocview.cpp` | "version 2 … or … any later version" ✅ |
| `crengine/src/lvrend.cpp` | ✅ |
| `crengine/src/lvtextfm.cpp` | ✅ |
| `crengine/src/lvstsheet.cpp` | ✅ |
| `crengine/src/lvfont/lvfntman.cpp` | ✅ |
| `crengine/src/lvtinydom/lvtinydomutils.cpp` | ✅ |
| `crengine/include/lvtinydom_common.h` | ✅ |

(Further core modules — `lvstring`, `lvxml`, `lvstream`, `lvdrawbuf` — live under the
same paths and are included in the `or-later=335` block.)

## 3. Reasoning of the verdict

1. **Repo level (authoritative):** the README explicitly declares the project GPL-2.0-**or-later**
   ("or (at your option) any later version"). As learned with the 1st candidate, that is
   the decisive evidence, stronger than individual file headers.
2. **File headers consistent:** 335 core files or-later, **0** only. A sample of
   7 core render files uniformly confirms the "or later" clause.
3. **Thirdparty cleanly separated:** `thirdparty/` and bundled third-party data
   (locale_data, xxhash, mathml_operators) have their own GPLv2-compatible licenses and
   are not counted in the core verdict.

**GPL-2.0-or-later ⇒ combinable with AGPL-3.0-or-later** (common denominator GPLv3/AGPLv3).
→ **GREEN.**

## Consequences / notes for the implementation

- On actual integration (phase 4): crengine-ng **only** behind the render seam
  (`Document`/`Viewer`) for EPUB; list all bundled third-party licenses (`thirdparty/` +
  locale_data/xxhash/mathml/fc-lang) in `NOTICE` (provenance obligation).
- Since the combined work is then AGPL-3.0-or-later, the AGPL source-disclosure obligation
  applies to the distribution unchanged.
