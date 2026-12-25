# crengine license scan — phase-0 gate

**Datum:** 2026-06-07
**Scanned source:** KOReader crengine fork — https://github.com/koreader/crengine.git
**Commit:** `e32ab969d293dabe5b68dddbede7b60c5ca772a2`
**Scan script:** `tools/crengine/scan-license.sh`
**Render path:** `crengine/src` + `crengine/include` (`*.cpp *.c *.h *.hpp`)

---

## Verdict: 🔴 RED — feature will NOT be built

**Reasoning:** The crengine core (the actual reflow render engine) is **GPL-2.0-only**,
not "-or-later". That is **incompatible** with our **AGPL-3.0-or-later** (via MuPDF) —
GPL-2.0-only code may not be linked with AGPL-3.0 code into one work.

### How this follows from the scan

The pure header scan yields:

```
SUMMARY or-later=12 only=0 unclear=114
```

`only=0` is **misleading** and must NOT be read as GREEN. Reason: practically the
entire core carries **no** versioned license header. Every file (e.g. `lvtinydom.cpp`,
`lvdocview.cpp`, `lvrend.cpp`, `lvtextfm.cpp`, `lvstsheet.cpp`, `lvpagesplitter.cpp`,
`lvstyles.cpp`, `lvfntman.cpp`) only says:

```
   CoolReader Engine
   (c) Vadim Lopatin
   This source code is distributed under the terms of
   GNU General Public License
   See LICENSE file for details
```

— "GNU General Public License", **without** a version number, **without** "or later". The version is
determined solely by the referenced LICENSE/README statement at repo level. That is why the
script correctly classifies these files as `unclear` (the file header alone is ambiguous).

### The repo level resolves `unclear` → **only**

- **`README.TXT`** (authoritative statement):
  > `LICENSE: All source codes (except thirdparty directory) are provided under the terms of GNU GPL license, version 2`
- **All `COPYING` files** in the repo (`cr3gui/COPYING`, `cr3wx/COPYING`, `tinydict/COPYING`)
  contain the full text **"GNU GENERAL PUBLIC LICENSE Version 2, June 1991"**.
- Across the whole repo (`README.TXT`, `changelog`, `CMakeLists.txt`) there is **no** "or later",
  **no** "version 3", **no** "either version 2 ... or any later version" for the core.
- There is **no** LICENSE file directly next to `crengine/` — the headers refer to the
  repo-wide "version 2" statement.

→ The 114 `unclear` core files are thus effectively **GPL-2.0-only**. That is the gate killer.

### Classification of the 12 `or-later` hits (do NOT count towards GREEN)

| File(s) | What it is | Relevance |
|---|---|---|
| `crengine/include/crgui.h`, `crengine/include/crskin.h` | real GPL "version 2 ... or (at your option) any later version" header; GUI skin/helpers, **not** core render | genuinely or-later, but peripheral modules |
| `crengine/include/encodings/big5.h`, `big5_2003.h`, `cp936ext.h`, `gb2312.h`, `gbkext1.h`, `gbkext2.h`, `jisx0213.h`, `ksc5601.h` (8 files) | **bundled GNU LIBICONV** — header says "GNU **Library** General Public License" (LGPL); the script matches the "or later" clause | 3rd-party, LGPL, not crengine core |
| `crengine/src/mdfmt.cpp`, `crengine/src/mdfmt.h` | **crengine-ng** code (Aleksey Chernov), genuine GPL-2.0-or-later (Markdown format) | genuinely or-later, but a single format module |

These outliers change nothing: the **core** (DOM, rendering, text layout, CSS, pagination,
font management) is uniformly attached to the GPL-2.0-**only** statement.

### `only` files (header scan)

None — the header scan finds **0** files with an explicit GPL-2.0-only SPDX/full text in the
file header. The `only` problem only arises from the **repo-LICENSE resolution** of the
`unclear` files (see above), not from any single file header.

### Core `unclear` files (all GPL-2.0-only via repo LICENSE)

All 114 `unclear` hits are crengine core or closely related format/util modules with the
"GNU General Public License / See LICENSE file" header, among them the render-critical:
`lvtinydom.{cpp,h}`, `lvdocview.{cpp,h}`, `lvrend.{cpp,h}`, `lvtextfm.{cpp,h}`,
`lvstsheet.{cpp,h}`, `lvstyles.{cpp,h}`, `lvpagesplitter.{cpp,h}`, `lvfntman.{cpp,h}`,
`lvdrawbuf.{cpp,h}`, `lvbmpbuf.{cpp,h}`, `lvstring.{cpp,h}`, `lvxml.{cpp,h}`,
`lvstream.{cpp,h}`, `lvimg.{cpp,h}`. None of them carries an "or later" clause; all are
subject to the repo-wide "version 2" statement. Full list see table below.

---

## Consequence for the feature

- crengine may **not** be vendored/linked into this AGPL-3.0-or-later project.
- Phase-0 gate = **RED**: the crengine-based reflow novel reader is **stopped**.
- **Way forward (to be decided separately, not part of this task):** stay with
  **MuPDF** for reflow reading (already AGPL, already seam B), solve EPUB reflow via MuPDF — the spec
  only ever saw crengine as an optional phase-4 path "if MuPDF's EPUB quality is not enough".
  No license conflict, no vendoring needed.

---

## Per-file table (header scan raw output)

> `unclear` = file header without a version → resolved via repo `README.TXT`/`COPYING` as **GPL-2.0-only**.
> `or-later` = header with an explicit "any later version" clause (or LGPL for `encodings/`).

| File | Header verdict |
|---|---|
| `crengine/include/bookformats.h` | unclear |
| `crengine/include/chmfmt.h` | unclear |
| `crengine/include/cp_stats.h` | unclear |
| `crengine/include/cr3version.h` | unclear |
| `crengine/include/crconcurrent.h` | unclear |
| `crengine/include/crengine.h` | unclear |
| `crengine/include/crgui.h` | or-later |
| `crengine/include/cri18n.h` | unclear |
| `crengine/include/crlocks.h` | unclear |
| `crengine/include/crsetup.h` | unclear |
| `crengine/include/crskin.h` | or-later |
| `crengine/include/crtest.h` | unclear |
| `crengine/include/crtrace.h` | unclear |
| `crengine/include/crtxtenc.h` | unclear |
| `crengine/include/cssdef.h` | unclear |
| `crengine/include/docxfmt.h` | unclear |
| `crengine/include/dtddef.h` | unclear |
| `crengine/include/encodings/big5_2003.h` | or-later |
| `crengine/include/encodings/big5.h` | or-later |
| `crengine/include/encodings/cp936ext.h` | or-later |
| `crengine/include/encodings/gb2312.h` | or-later |
| `crengine/include/encodings/gbkext1.h` | or-later |
| `crengine/include/encodings/gbkext2.h` | or-later |
| `crengine/include/encodings/jisx0213.h` | or-later |
| `crengine/include/encodings/ksc5601.h` | or-later |
| `crengine/include/epubfmt.h` | unclear |
| `crengine/include/fb2def.h` | unclear |
| `crengine/include/fb3fmt.h` | unclear |
| `crengine/include/gammatbl.h` | unclear |
| `crengine/include/hist.h` | unclear |
| `crengine/include/hyphman.h` | unclear |
| `crengine/include/lstridmap.h` | unclear |
| `crengine/include/lvarray.h` | unclear |
| `crengine/include/lvautoptr.h` | unclear |
| `crengine/include/lvbmpbuf.h` | unclear |
| `crengine/include/lvdocviewcmd.h` | unclear |
| `crengine/include/lvdocview.h` | unclear |
| `crengine/include/lvdocviewprops.h` | unclear |
| `crengine/include/lvdrawbuf.h` | unclear |
| `crengine/include/lvfnt.h` | unclear |
| `crengine/include/lvfntman.h` | unclear |
| `crengine/include/lvhashtable.h` | unclear |
| `crengine/include/lvimg.h` | unclear |
| `crengine/include/lvmemman.h` | unclear |
| `crengine/include/lvopc.h` | unclear |
| `crengine/include/lvpagesplitter.h` | unclear |
| `crengine/include/lvplatform.h` | unclear |
| `crengine/include/lvptrvec.h` | unclear |
| `crengine/include/lvqueue.h` | unclear |
| `crengine/include/lvrefcache.h` | unclear |
| `crengine/include/lvref.h` | unclear |
| `crengine/include/lvrend.h` | unclear |
| `crengine/include/lvstream.h` | unclear |
| `crengine/include/lvstring.h` | unclear |
| `crengine/include/lvstsheet.h` | unclear |
| `crengine/include/lvstyles.h` | unclear |
| `crengine/include/lvtextfm.h` | unclear |
| `crengine/include/lvthread.h` | unclear |
| `crengine/include/lvtinydom.h` | unclear |
| `crengine/include/lvtypes.h` | unclear |
| `crengine/include/lvxml.h` | unclear |
| `crengine/include/mathml.h` | unclear |
| `crengine/include/odtfmt.h` | unclear |
| `crengine/include/pdbfmt.h` | unclear |
| `crengine/include/props.h` | unclear |
| `crengine/include/renderutil.h` | unclear |
| `crengine/include/rtfcmd.h` | unclear |
| `crengine/include/rtfimp.h` | unclear |
| `crengine/include/s32utils.h` | unclear |
| `crengine/include/textlang.h` | unclear |
| `crengine/include/txtselector.h` | unclear |
| `crengine/include/w32utils.h` | unclear |
| `crengine/include/wolutil.h` | unclear |
| `crengine/include/wordfmt.h` | unclear |
| `crengine/include/xutils.h` | unclear |
| `crengine/src/bookformats.cpp` | unclear |
| `crengine/src/chmfmt.cpp` | unclear |
| `crengine/src/cp_stats.cpp` | unclear |
| `crengine/src/crconcurrent.cpp` | unclear |
| `crengine/src/crgui.cpp` | unclear |
| `crengine/src/cri18n.cpp` | unclear |
| `crengine/src/crskin.cpp` | unclear |
| `crengine/src/crtest.cpp` | unclear |
| `crengine/src/crtxtenc.cpp` | unclear |
| `crengine/src/docxfmt.cpp` | unclear |
| `crengine/src/epubfmt.cpp` | unclear |
| `crengine/src/fb3fmt.cpp` | unclear |
| `crengine/src/hist.cpp` | unclear |
| `crengine/src/hyphman.cpp` | unclear |
| `crengine/src/lstridmap.cpp` | unclear |
| `crengine/src/lvbmpbuf.cpp` | unclear |
| `crengine/src/lvdocview.cpp` | unclear |
| `crengine/src/lvdrawbuf.cpp` | unclear |
| `crengine/src/lvfnt.cpp` | unclear |
| `crengine/src/lvfntman.cpp` | unclear |
| `crengine/src/lvimg.cpp` | unclear |
| `crengine/src/lvmemman.cpp` | unclear |
| `crengine/src/lvopc.cpp` | unclear |
| `crengine/src/lvpagesplitter.cpp` | unclear |
| `crengine/src/lvrend.cpp` | unclear |
| `crengine/src/lvstream.cpp` | unclear |
| `crengine/src/lvstring.cpp` | unclear |
| `crengine/src/lvstsheet.cpp` | unclear |
| `crengine/src/lvstyles.cpp` | unclear |
| `crengine/src/lvtextfm.cpp` | unclear |
| `crengine/src/lvtinydom.cpp` | unclear |
| `crengine/src/lvxml.cpp` | unclear |
| `crengine/src/mathml.cpp` | unclear |
| `crengine/src/mathml_operators.h` | unclear |
| `crengine/src/mathml_table_ext.h` | unclear |
| `crengine/src/mdfmt.cpp` | or-later |
| `crengine/src/mdfmt.h` | or-later |
| `crengine/src/odtfmt.cpp` | unclear |
| `crengine/src/odxutil.cpp` | unclear |
| `crengine/src/odxutil.h` | unclear |
| `crengine/src/pdbfmt.cpp` | unclear |
| `crengine/src/props.cpp` | unclear |
| `crengine/src/renderutil.cpp` | unclear |
| `crengine/src/rtfimp.cpp` | unclear |
| `crengine/src/s32utils.cpp` | unclear |
| `crengine/src/textlang.cpp` | unclear |
| `crengine/src/txtselector.cpp` | unclear |
| `crengine/src/w32utils.cpp` | unclear |
| `crengine/src/wolutil.cpp` | unclear |
| `crengine/src/wordfmt.cpp` | unclear |
| `crengine/src/xutils.cpp` | unclear |

```
SUMMARY or-later=12 only=0 unclear=114
```
