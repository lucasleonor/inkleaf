# Guided Comic Reader — Design spec

**Date:** 2026-06-06
**Status:** approved (brainstorming complete)
**Reference:** Spec §11 (guided-view UI open), `guided-view` module (detector done),
invariant 4 (deterministic viewer resolution), seam B (render/E-Ink).

## Goal

A **guided comic reading mode** for E-Ink: essentially a paged reader (full page,
page turning), extended with panel-by-panel zoom. Comics often have small text;
on a 7" E-Ink display a full page is hard to read. The user taps a panel and
reads it enlarged; forward jumps to the next panel — without zoom-out — and across
page boundaries.

The `PanelDetector` (`guided-view`, pure Kotlin XY-Cut) already delivers panels **sorted in
reading direction**. That solves "which direction is the next panel":
**next panel = next index of the sorted list.** No additional direction detection needed.

## Non-goals (YAGNI)

- No ML/OpenCV panel detection — the XY-Cut detector suffices.
- No MuPDF render path for comics — streaming via Coil stays.
- No auto-detection of content type — viewer resolution stays deterministic.
- No panel transition with animation/pan — E-Ink, instant state changes.

## Architecture

### 1. Seam B — new `ViewerType.COMIC`

Extend `ViewerType`: `PAGED, WEBTOON, EPUB, COMIC`.

Change `ResolveViewerType.map(ContentType)` — **only one line**:

```
ContentType.MANGA   -> ViewerType.PAGED      // unchanged
ContentType.COMIC   -> ViewerType.COMIC      // was PAGED
ContentType.WEBTOON -> ViewerType.WEBTOON    // unchanged
ContentType.NOVEL   -> ViewerType.EPUB       // unchanged
```

`ContentType` already has COMIC — **no new enum value**. The 6-level
priority rule (override → EPUB → VERTICAL/WEBTOON → shelf fallback → format → else)
stays untouched. A comic shelf (`defaultContentType = COMIC`) or a
series override `COMIC` will resolve to `ViewerType.COMIC` from now on.

App side: extend `ViewerMode` (currently `PAGED, WEBTOON`) with `COMIC`;
`ViewerType.COMIC → ViewerMode.COMIC`. `ReaderRoute` routes `ViewerMode.COMIC` to the
new `ComicReaderScreen`. Update the `komga-viewer-type-resolution` skill accordingly.

### 2. pixels source — Coil bitmap, no MuPDF

The detector needs `RenderedPage` (pixel array). The Komga page is decoded to a bitmap
by Coil anyway.

- Coil `AsyncImage`/`ImageRequest` with `target`/`listener` to grab the decoded bitmap.
- **Downscale** the bitmap to detection resolution (~1000px width) — XY-Cut does not need
  full resolution, that saves memory and time.
- Build `RenderedPage(pixels, width, height)` from the downscale bitmap
  (`getPixels` → IntArray ARGB_8888).
- `PanelDetector.detect(page, direction)` → `List<PanelRect>` (in downscale space).
- **Rescale coordinates** back to the actual display size of the page for the
  zoom rectangle (`scaleX = displayW / detectW` etc.).

**Reading direction:** from `Series.readingDirection`: `LTR → LEFT_TO_RIGHT`,
`RTL → RIGHT_TO_LEFT`. (VERTICAL/WEBTOON never land here — those are WEBTOON.)
Default when unspecified: `LEFT_TO_RIGHT`.

**Caching:** cache detected panels per page index (`Map<Int, List<PanelRect>>`),
detection runs exactly once per page, on `Dispatchers.Default`.

### 3. States & interaction

Two states: **full page** and **zoomed**.

| State | Tap on panel | Tap gutter/edge | Tap left / right | HW buttons (Boox/volume) |
|---|---|---|---|---|
| **Full page** (≥2 panels) | Zoom into **this** panel | Chrome overlay | — (whole tap area = panel hit zones) | turn whole page |
| **Zoomed** | — | — | left = previous panel, right = next panel | previous / next panel |
| **Full page** (0/1 panel, fallback) | — | center = chrome | left = previous, right = next page | turn whole page |

Rules:
- **Entry:** tap on any panel starts guided **exactly there** (tap on
  panel 3 of 4 → start at index 2). Tap **not** on a panel (gutter/edge) →
  chrome overlay. If no panel is ever tapped, it stays a pure paged reader and the
  buttons turn pages.
- **Zoomed, center tap:** zoom out back to the full page.
- **Panel zoom:** fit the panel rectangle with a small margin to fill the screen,
  **instantly** (no animation).
- **Page boundary:** "next" beyond the last panel → silently turn the page in the background,
  show the first panel of the next page. "previous" before the first panel →
  last panel of the previous page. If the neighboring page has 0/1 panel → show its full page.

### 4. Fallback + toggle

- **Auto-fallback:** detector returns 0 or 1 panel → this page behaves like pure
  paged (full page, page-tap zones thirds layout). Splash/double pages
  thus come as a whole. Detector thresholds stay at defaults.
- **Manual toggle:** the chrome overlay contains a guided toggle (on/off). Off →
  the whole `ComicReaderScreen` behaves like a paged reader (no panel detection,
  no panel taps). State lives in the `ComicReaderViewModel` (session). Default: on.

### 5. E-Ink refresh

Panel change and zoom-out are image changes → **full refresh** via the existing
`OnyxRefresher`/`RefreshScheduler` (analogous to page turns in the paged reader). No blind
`invalidate`. No-op on non-Boox (HW-gated).

## Components (cut)

| Unit | Module | Task | Depends on |
|---|---|---|---|
| `PanelDetector` (existing) | `guided-view` | XY-Cut → sorted `List<PanelRect>` | `domain` (RenderedPage) |
| `ViewerType.COMIC` + `ResolveViewerType` | `domain` | resolve COMIC | — |
| `PanelGeometry` (new, pure) | `app` or `guided-view` | coordinate rescaling downscale→display, zoom rectangle | — |
| `GuidedNavigator` (new, pure) | `app` | panel sequence logic incl. page boundaries (index→(page,panel)) | — |
| `ComicReaderViewModel` (new) | `app` | state (full page/zoomed, current page/panel), trigger detection, cache, toggle | `guided-view`, source, settings |
| `ComicReaderScreen` (new) | `app` | Compose: full page (Coil) + zoomed panel + tap zones + chrome | ViewModel |

`GuidedNavigator` and `PanelGeometry` are **pure** → test-driven-friendly, testable in isolation.
The screen is a thin imperative shell.

## Data flow

```
Series.readingDirection ─┐
Komga page (URL) → Coil → bitmap ─ downscale → RenderedPage
                                                    │
                              PanelDetector.detect ─┴→ List<PanelRect> (cache[page])
                                                    │
   Tap (x,y) → PanelGeometry.hitTest → PanelIndex ──┤
                                                    │
   forward/back → GuidedNavigator.step(page,panel) → (page', panel') │
                                                    │
   PanelGeometry.zoomRect(panel, displaySize) → Compose graphicsLayer/Crop
```

## Error handling

- Bitmap decode fails / Coil delivers nothing → page as full page without panels
  (fallback). No crash.
- Detection throws/empty → empty list → fallback.
- Neighboring page not yet decoded on a page-boundary jump → show its full page until
  its panels are there (lazy), then the first panel.

## Tests (test-driven)

Pure unit tests first (red-green-refactor):

- `PanelGeometry`: rescaling downscale→display (set), zoom rectangle with margin,
  `hitTest` hits the right panel / hits no panel (gutter) → null.
- `GuidedNavigator`: forward within a page; forward beyond the last panel → next
  page panel 0; backward before the first panel → previous page last panel; neighboring page with
  0/1 panel → full page; boundaries (first/last page of the book).
- Fallback: 0/1 panel → paged behavior.
- `ResolveViewerType`: COMIC override and COMIC shelf fallback → `ViewerType.COMIC`
  (addition to the existing level tests).
- `PanelDetector`: existing tests stay green.

E2E: local test Komga (see `local-test-komga`), comic series, set the `COMIC` tag via
`PATCH /api/v1/series/{id}/metadata` → reader opens `ComicReaderScreen`,
panel tap zooms, forward runs across a page boundary. Verify on the `eink_test`
emulator (1264×1680@300) or a real Boox.

## Final artifact

Domain skill `komga-guided-comic-reader` (`.claude/skills/`), Onyx/seam-conformant, holding the
binding interaction and resolution rules (analogous to `komga-viewer-type-resolution`).
