# Design: novel reader (Reflow, crengine) — KOReader-like typography

**date:** 2026-06-07
**Status:** Approved (brainstorming)
**affects:** seam B (`Document`), new module `render-crengine`, `domain/render`,
`ResolveViewerType`, new `ViewerType.NOVEL`, sync queue (`SyncingSource`),
new reader screen + typo panel (`eink-ui`), font/hyphenation assets, `NOTICE`/provenance.

## Problem & goal

The existing EPUB path (`EpubReaderScreen` + `ReaderViewModel.renderEpubPage`)
renders EPUBs as **fixed bitmap pages** via MuPDF (`AndroidDrawDevice.drawPage`
with a fixed zoom, no `layout()`). For **novels**, everything that makes
comfortable reading is missing: font size, line spacing, margins, font family,
justification, hyphenation — the KOReader buttons.

Goal: a **novel reader** with reflowable text and KOReader-style
typography control, **E-ink optimized** and **offline-first**. Source-agnostic
via the existing render seam — new engine **behind** the `Document` interface,
no core rebuild. The **previous fixed EPUB bitmap viewer is abolished**: every
reflowable file will in future run through the NOVEL reader.

### Reader types after this change

| ViewerType | Content | Trigger |
|---|---|---|
| **PAGED** | Manga/comic paging (image per page, zoom/crop) | Fallback (no tag) · CBZ/CBR/PDF |
| **WEBTOON** | Endlos-Vertikal-Scroll | `webtoon`-Tag / readingDirection VERTICAL·WEBTOON |
| **COMIC** | Guided panel zoom | `comic` tag |
| **NOVEL** *(new)* | **Reflowable flowing text**, all typography buttons | `novel` tag · **every EPUB/MOBI/FB2 format** |

`ViewerType.EPUB` **is removed**; `EpubReaderScreen` + `ReaderViewModel.renderEpubPage`
are removed.

### Formate (Recherche-result)

- **Reflowable (goal of this reader):** EPUB, MOBI, FB2, AZW3 (DRM-free) — crengine
  covers all via the same path. ("mimi format" = **MOBI**.)
- **PDF: no true reflow.** Fixed text, absolutely positioned. Stays with the
  existing `PagedViewer` (zoom/crop), **not** part of this reader.
- **DRM Kindle (AZW with DRM):** not supported.

## decisions (Brainstorming)

| # | Decision |
|---|---|
| Ratio | **`ViewerType.NOVEL`** (reflow) fully replaces the fixed EPUB bitmap viewer. `ViewerType.EPUB` + `EpubReaderScreen` are removed. All EPUBs → NOVEL. |
| Engine | **crengine-ng** (modernized CoolReader fork, **GPL-2.0-or-later** → AGPL-compatible; phase-0 gate passed) as new `Document` impl. Real KOReader typography quality (hyphenation, justification without "rivers"). The KOReader `crengine` fork was rejected in the gate (GPL-2.0-only). |
| Typography buttons v1 | Font size · line spacing · page margins · font family + justification + hyphenation. |
| Bonus v1 | Status footer (% / page / chapter) · table of contents (TOC) · full-text search · go-to-%. |
| Settings scope | **Global**, persisted (one set for all novels). |
| Display | **Paged-only** (paging, full refresh on image change). |
| Progress | **Local: crengine xpointer** (exact, font-independent) as SSoT. **To Komga: only `totalProgression` %** via sync queue. |

## non-goals (YAGNI)

- **No** continuous scroll in v1 (e-ink ghosting; that is the webtoon viewer's job).
- **No** pinch zoom (reflow — "closer" = larger font).
- **No** per-book typography override in v1 (global; override later).
- **No** full CFI↔xpointer bridge (only coarse %-seek on Komga pull).
- **No** PDF reflow.
- **Not in v1:** bookmarks/highlights/notes, dictionary (StarDict),
  Wikipedia, translation, vocabulary trainer, TTS, reading stats, profiles.
- **No** silent MuPDF fallback if crengine fails (see phase 0).

## Phase 0 — license gate (hard, before any NDK line) — ✅ passed (2026-06-07)

crengine is GPL-2.0 (partly -or-later). The project is **AGPL-3.0-or-later**
(MuPDF). **GPL-2.0-only ⨯ AGPL-3.0 = Lizenzkonflikt.** Nur GPL-2.0-**or-later**
(or otherwise GPL-3 compatible) can be raised to (A)GPL-3.

**result:** KOReader-`crengine`-Fork = **RED** (GPL-2.0-only). **`crengine-ng`**
(`gitlab.com/coolreader-ng/crengine-ng` @ `ec57cc1`) = **GREEN** (GPL-2.0-or-later,
README "or (at your option) any later version"; Kern `only=0`, all `unclear` =
thirdparty MIT/BSD/MPL). Reports: `tools/crengine/LICENSE-SCAN.md` (RED) +
`LICENSE-SCAN-NG.md` (GREEN). → **Engine = crengine-ng.**

**This step ran before everything else. No vendoring, no build before it.**

- **0a — header scan (automated):** fetch crengine source, run a script over all
  `.c/.cpp/.h/.hpp` in the **render path**. Classify the license statement per file:
  SPDX tag (`GPL-2.0-or-later` vs `GPL-2.0-only`) or the plain-text header ("version 2 … or … any later version" vs. "version 2" without
  "later"). Report = table file → finding. Files without a clear statement are
  flagged as **unclear** (= treated as red until clarified).
  flagged as **unclear** (= treated as red until clarified).
- **0b — Entscheidungsknoten:**
  - **Green:** all files in the render path GPL-2.0-or-later / GPL-3 compatible →
    continue to phase 1.
  - **Red:** **a single** GPL-2.0-only or unclear file in the render path →
    **stop.** Feature is not built. Return to the user for a new decision.
    "So be it" is agreed as an accepted result — no automatic
    Fallback.
- **0c — Documentation:** license finding, crengine source (permalink), version,
  capture date → `NOTICE` + provenance file (rule `data-provenance`).
  Bundled fonts and hyphenation patterns likewise (name/URL/license/version).

## Architecture overview

```
app (Compose) ─ NovelReaderScreen + Typo-Panel + Footer/TOC/Search (eink-ui)
     │ calls via domain interface, knows NO engine
     ▼
domain/render
     ReflowableDocument : Document      ← seam extension (engine-neutral)
     ReflowConfig (value)                ← em/lineHeight/margins/font/align/hyph
     Chapter, SearchHit                 ← TOC / Search
     │
     ▼ NAHT B
render-crengine (NEW, NDK)              render-core (MuPDF, unchanged)
     CrengineDocument : ReflowableDocument
     cr3-JNI-Bridge → crengine (C++)
     → renders page into bitmap → RenderedPage
```

- **Above the seam** (`app`, `domain`) no crengine knowledge. No
  `import …crengine…` outside the module — otherwise the seam is violated.
- `render-crengine` depends **only** on `domain` (module boundary rule).
- MuPDF (`render-core`) stays untouched; could later implement a subset of
  `ReflowableDocument` — the interface therefore stays neutral.

## components in the Detail

### 1. seam extension — `ReflowableDocument` (domain/render)

The existing `Document` (pageCount/pageSize/renderPage/close) cannot do reflow.
New sub-interface, **engine-agnostic** (no crengine jargon in the name):

```kotlin
interface ReflowableDocument : Document {
     /** Re-layout with a new typography config; afterwards pageCount() changes. */
    fun applyLayout(cfg: ReflowConfig)    /** Table of contents: title + stable anchor. */
    fun chapters(): List<Chapter>

     /** xpointer of the currently visible page (font-independently stable). */
    fun currentAnchor(): String

     /** Exact jump (resume on the same device, TOC, search hit). */
    fun seekToAnchor(anchor: String)

    /** Grobes %-Seek (Komga-Pull, Cross-Device). */
    fun seekToProgress(fraction: Float)

    /** full-text search; Hit = Anker + Snippet. */
    fun search(query: String): List<SearchHit>
}

data class Chapter(val title: String, val anchor: String, val depth: Int)
data class SearchHit(val anchor: String, val snippet: String)
```

- `pageCount()`/`renderPage(index, …)` operate on the
  **current** pagination after `applyLayout` (crengine paginates internally by viewport+em).
- render target stays strictly bitmap → `RenderedPage` (Domain Android-frei).

### 2. `ReflowConfig` (domain value) + CSS-Mapping

```kotlin
data class ReflowConfig(
     val fontSizeEm: Float,           // font size (crengine: em / render DPI)
    val lineHeight: Float,           // 1.0 .. 2.0
    val margin: Margins,             // T/B/L/R in dp/px
     val fontFamily: String,          // bundled font name
    val textAlign: TextAlign,        // LEFT | JUSTIFY
    val hyphenation: Hyphenation,    // OFF | Language(lang)
)
```

- **pure mapping function** `ReflowConfig → crengine properties/CSS` —
  unit-testable without an engine. Line spacing/margins/align via crengine style props
  or user CSS; font size via em/render DPI; hyphenation via language patterns.

### 3. ViewerType resolution (`ResolveViewerType`)

- `ViewerType` loses `EPUB`, gets `NOVEL`. `ContentType.NOVEL` exists
  already.
- **Stage order stays unchanged** (rule `komga-viewer-type-resolution`,
  "do not reorder"). Only two targets change:
  - **Step 2:** `book.format == EPUB → NOVEL` (instead of `→ EPUB`).
  - **`map`:** `NOVEL → ViewerType.NOVEL` (instead of `→ EPUB`).
- Result rule:
  1. Override → map · 2. Format EPUB → **NOVEL** · 3. VERTICAL/WEBTOON → WEBTOON
  · 4. Fallback → map · 5. CBZ/CBR/PDF → PAGED · 6. PAGED.
  `map`: MANGA→PAGED, COMIC→COMIC, WEBTOON→WEBTOON, **NOVEL→NOVEL**.
- **Deterministic**, no auto-detection (invariant #4). Every `.epub`/reflowable
  file lands in the NOVEL reader — no tag needed; the `novel` tag additionally
  covers non-EPUB cases/shelf defaults.
- `docs/domain/viewer-type-resolution.md` + Skill `komga-viewer-type-resolution`
  adjust accordingly (stage-2 target, map table, EPUB→NOVEL).

### 4. NovelReaderScreen (app, `eink-ui`)

- **Paged**: HW buttons + tap zones page; tap center = chrome on/off, otherwise
  immersive. Page change/re-layout as a **deliberate full refresh** over
  `RefreshScheduler`/`EinkController`.
- **Render**: `renderPage(currentIndex)` → Bitmap → `FilteredReaderImage`
  (E-Ink-color filter-seam is preserved).
- **No animation** — all transitions gated via `LocalEinkMode`
  (rule `animation-gating`).

### 5. Typo-Panel (app, `eink-ui`)

- `BaseDialog`/bottom sheet, max. one dialog at a time, hardware back = close.
- Labeled **Lucide icons** via the `AppIcons` registry; 1.5px border, flat.
- Controls: font size (±), line spacing, margins, font picker,
  left/justify, hyphenation on/off. Change → `applyLayout` → full refresh.
- All texts via `i18n` (DE+EN, real umlauts, compile-time parity).

### 6. Progress + sync (offline-first)

- **Local (SSoT):** table `novel_progress` (Room), key `sourceId`+bookId,
  columns: `anchor` (xpointer), `fraction` (0..1), `dirty`, `updatedAt`.
  Resume on the same device → `seekToAnchor(anchor)` exact.
- **To Komga:** via `SyncingSource`/sync queue only push `totalProgression` %
  (`dirty`→queue, like the existing progress sync). Pull = `seekToProgress(%)`
  (rough, cross-device).
- Room migration following the **recreate-table pattern** (rule
  `room-migration-destructive-pitfall`) — no `ALTER ADD COLUMN+DEFAULT`.

### 7. TOC · Footer · Search

- **Footer:** %, page (of the current pagination), chapter title — via `i18n`.
- **TOC:** `chapters()` → list → `seekToAnchor`.
- **Search:** input → `search(query)` → hit list (snippet) → `seekToAnchor`.

### 8. Fonts & Hyphenation (Assets)

- Bundle 2–3 E-ink-suitable fonts (serif e.g. Literata/Bitter + one sans),
  register them with crengine.
- hyphenation patterns **DE + EN** include.
- Licenses of all assets → `NOTICE` + provenance (capture date, URL, license).

## data flow

```
Bytes (KomgaSource: Stream/Download)
   → CrengineDocument.open(bytes, formatHint)
   → applyLayout(ReflowConfig from global settings)
   → seekToAnchor(stored xpointer)  [Resume]
   → renderPage(index) → Bitmap → FilteredReaderImage
paging / typography change → applyLayout/seek → full refresh
page settled → currentAnchor() + fraction → novel_progress (dirty)
                → sync queue → Komga totalProgression %
```

## error handling

- crengine-Open fails (broken/DRM-File) → clear error tile in the reader,
  no crash; book stays in the library.
- Missing/invalid xpointer (e.g. after a source update) → fallback to
  `seekToProgress(fraction)`, otherwise the beginning.
- Non-Boox HW → `NoOpEinkController` (full refresh = no-op), reader runs.

## Tests (test-driven + E2E)

**Pure unit (first, set + empty/null):**
- `ResolveViewerType` with `NOVEL` tag and fallbacks.
- `ReflowConfig → crengine properties/CSS` Mapping.
- progress mapper: `currentAnchor`/`fraction` ↔ `novel_progress` ↔ Komga-%.
- License scan classifier (or-later vs only vs unclear) as a pure function.

**Instrumented / E2E (local test Komga, emulator `eink_test` 1264×1680@300):**
- Open novel → change font size → `pageCount` changes → position
  (xpointer) is preserved.
- Progress → `dirty` → %-push to Komga; pull → coarse %-seek.
- TOC-Sprung, Suchtreffer-Sprung.
- Boox screenshot for real typography quality (hyphenation/justification).

## build order

0. **License gate** (0a scan → 0b nodes → 0c docs). Red = end.
1. **Spike:** crengine NDK cross-build + minimal JNI render of **one** page
   into a bitmap (de-risk build + license path).
2. **seam extension** `ReflowableDocument`/`ReflowConfig`/`Chapter`/`SearchHit`
   in `domain`, unit tests for the mapping.
3. **ViewerType.NOVEL** + `ResolveViewerType` change (stage-2 target + map,
   `EPUB` out); update docs/skill.
4. **NovelReaderScreen** (paged) + render path via `CrengineDocument`;
   **remove `EpubReaderScreen` + `renderEpubPage`**, switch reader dispatch.
5. **Typography panel** + `ReflowConfig` application + global settings persistence.
6. **Progress** (`novel_progress`, xpointer) + Komga %-sync (`SyncingSource`).
7. **TOC + footer + full-text search + go-to-%**.
8. **Bundle fonts/hyphenation** + `NOTICE`/provenance final.

## Risks

- **R0 (showstopper):** crengine license not or-later → feature is dropped
  (Phase 0, accepted).
- **R1:** crengine NDK build (freetype/harfbuzz/fribidi/png/jpeg/zlib/utf8proc) is
  costly — spike first, CoolReader/KOReader as reference.
- **R2:** xpointer↔Komga-% is lossy (cross-device only coarse) — deliberate
  accepted; local resume stays exact.
- **R3:** crengine APK size contribution (engine + fonts + hyph patterns) — keep in view.
