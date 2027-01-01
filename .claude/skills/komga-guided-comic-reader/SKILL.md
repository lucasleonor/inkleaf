---
name: komga-guided-comic-reader
description: Use when touching the Guided Comic Reader in the Komga-Reader (ViewerType.COMIC, ComicReaderScreen/ViewModel, panel-by-panel zoom, PanelDetector wiring, GuidedNavigator/PanelGeometry). Records the binding interaction, pixel-source, and resolution rules so the guided panel reading flow and the E-Ink invariants are not accidentally broken.
---

# Guided Comic Reader (domain/reader rule)

Comic reading mode for E-Ink: at its core a paged reader (full page, page turning) +
**panel-by-panel zoom**. Seam-conformant — panel detection is provided by the external lib **comic-cutter**
(`io.github.gabriel-graf:comic-cutter-jvm` + `comic-cutter-onnx-jvm`, package `com.panela.comiccutter.*`)
via the `PanelSource` seam (geometric OR ML); pixels come from Coil, streaming remains. The former
in-tree module `:guided-view` has been deleted. Full text:
`docs/superpowers/specs/2026-06-06-guided-comic-reader-design.md`.

## Resolution — `ViewerType.COMIC`

`ViewerType = PAGED, WEBTOON, EPUB, COMIC`. In `ResolveViewerType.map`:

```
MANGA   -> PAGED      COMIC -> COMIC      WEBTOON -> WEBTOON      NOVEL -> EPUB
```

`ContentType.COMIC` already exists — **no new enum value**. The 6-level
priority rule from [[komga-viewer-type-resolution]] remains unchanged; only the COMIC mapping
changes from PAGED to COMIC. App: `ViewerMode.COMIC`, `ReaderRoute` → `ComicReaderScreen`.

## Pixel source — Coil, NEVER MuPDF

No full download for streaming. Flow per page:
Coil decodes the Komga page → grab the bitmap → **downscale** to ~1000px width →
`RenderedPage` (ARGB IntArray) → `ComicPageLoader.detect(page, panelSource)` calls the
`com.panela.comiccutter.PanelSource` provided by the `PanelSourceProvider` and **sorts** the result
with `ReadingOrder.sort(panels, LEFT_TO_RIGHT)` into reading order. **This sorting is mandatory:** the
ML `PanelSource` delivers panels in **confidence order**, not reading order; the geometric
source was already sorted → sorting is idempotent there.
Panel coordinates live in the downscale space → **scale back up** to display size
(`PanelGeometry`) for the zoom rectangle. Detection **once per page**, cached
(`Map<page, List<PanelRect>>`), on `Dispatchers.Default`.

**Which `PanelSource`? (`PanelSourceProvider`, @Singleton):** `GeometricPanelSource()` by default;
`MlPanelSource(OnnxModelRunner(bytes), MlFilter(...))`, when `SettingsRepository.useMlDetection` is on
(toggle in Settings → Comic, default **true**) **and** a `PANEL_MODEL` plugin (data-only APK with
an ONNX model asset) is installed (`PluginHost.binaryDataPluginBytes(PANEL_MODEL)`). Every error
(no plugin, ONNX init) **degrades cleanly** to geometric; the chosen source is cached. The
reader is **agnostic** to geometric-vs-ML — only the raw detection differs.

Reading direction: `Series.readingDirection` `LTR → LEFT_TO_RIGHT`, `RTL → RIGHT_TO_LEFT`,
default `LEFT_TO_RIGHT`. (VERTICAL/WEBTOON are never COMIC.)

## The central point: "next panel" is solved

`ComicPageLoader` delivers panels **sorted in reading direction** (`ReadingOrder.sort`, see above). Next
panel = next list index. **Don't build your own direction detection** — that is the most common
mistake. `GuidedNavigator` only steps through the sorted list and across page boundaries.

## Interaction — state-dependent

A tap in the middle means something different per state (no contradiction):

| State | Tap panel | Tap gutter/edge | Tap left / right | HW buttons |
|---|---|---|---|---|
| Full page (≥2 panels) | zoom into **this** panel | chrome overlay | (whole area = panel hit) | turn whole page |
| Zoomed | — | — | left=previous, right=next panel | previous/next panel |
| Full page (0/1 panel) | — | middle=chrome | left/right = page | turn whole page |

- Tap on **any** panel starts guided **exactly there** (tap on panel 3 → start 3).
- No panel tapped → pure paged reader, buttons turn pages.
- Zoomed, middle tap = zoom out to full page.
- **Page boundary:** forward past the last panel → next page panel 0 (silent page turn);
  backward before the first panel → previous page last panel. Neighboring page with 0/1 panel → full page.
- Panel zoom = rectangle + small margin filling the screen, **immediately, no animation** (E-Ink).

## Fallback + toggle

- **Auto:** 0/1 panel detected → page behaves like paged (third zones).
  Splash/double pages come as one unit. Detector thresholds stay default.
- **Manual:** guided toggle in the chrome overlay. Off → the whole `ComicReaderScreen` = pure
  paged. Session state in the ViewModel. Default on.

## E-Ink

Panel change/zoom-out = image change → full refresh via `OnyxRefresher`/`RefreshScheduler`
(like page turns). No blind invalidation. No-op on non-Boox (HW-gated).
E-Ink design language applies ([[komga-eink-ui-polish]]): flat, 1.5px border, monochrome, no animation.

## Detector algorithm — now in the external lib `comic-cutter`

The detection algorithm itself **no longer lives in the app repo** — it was extracted with `:guided-view`
into the lib **comic-cutter** (`com.panela.comiccutter.*`). Two sources behind the `PanelSource` seam:
- **`GeometricPanelSource`** — the pure flood-fill/connected-components detector (profile-XY cut +
  flood fallback), functionally the successor of the old in-tree `PanelDetector`.
- **`MlPanelSource`** — an ONNX model (`OnnxModelRunner` from `comic-cutter-onnx-jvm`, sub-package
  `com.panela.comiccutter.onnx`) behind `MlFilter` (confidence/overlap thresholds). Model bytes come
  from an installed `PANEL_MODEL` plugin.

**Behavior caveat:** the lib's geometric algorithm differs from the old in-tree detector
(it adds a merge-over-split arbitration). Geometric panel *results* may therefore differ slightly
from before — that is **expected, not a regression**.

**Degenerate guard (in the ViewModel — host-side, unchanged):** if the `PanelSource` delivers <2 panels OR
one panel covers >85 % of the page area → full-page fallback (page behaves like paged, no
panel zoom). Applies to geometric AND ML alike.

**Letterbox-aware tap/zoom:** tap coordinates and the zoom rectangle are computed against the
content rectangle (with ContentScale.Fit: `contentW`×`contentH` within the viewport), not
against the raw viewport. `PanelGeometry.fitScale(panel, contentW, contentH, viewportW, viewportH,
marginFraction)` returns the correct factor including the letterbox offset.

## Interface (who goes where)

- `PanelSource` (`GeometricPanelSource`/`MlPanelSource`), `PanelGeometry`, `GuidedNavigator`,
  `ReadingOrder` — **external in `comic-cutter`** (`com.panela.comiccutter.*`), not in the app repo; don't
  fork, program against the lib.
- `PanelSourceProvider` (`app/ui/reader`, @Singleton) — selects geometric vs. ML, caches, degrades.
- `ComicPageLoader` (`app/ui/reader`) — Coil pixels → `RenderedPage` → `panelSource.detect` →
  `ReadingOrder.sort`.
- `ComicReaderViewModel` — state, trigger detection (injects `PanelSourceProvider`), cache,
  toggle, degenerate guard.
- `ComicReaderScreen` — thin Compose shell (Coil full page + zoomed panel + tap zones).

## Anti-patterns (reject immediately)

- Own "direction detection" for the next panel — `ReadingOrder.sort` already sorts.
- Omitting the `ReadingOrder.sort` sorting because "geometric was already sorted" — the ML source
  delivers confidence order; without sorting, guided jumps around chaotically.
- MuPDF/full download for comic pixels — downscale the Coil bitmap.
- Animated panel pan/zoom on E-Ink.
- New `ContentType` value — COMIC exists.
- Panel tap logic against non-upscaled downscale coordinates (hit lands off target).
- Tap/zoom against the viewport instead of the content rectangle (ignoring letterbox) — hit and zoom pivot don't match.

References: [[komga-viewer-type-resolution]], [[komga-eink-ui-polish]], the `comic-cutter` lib (panel detection,
formerly the deleted `:guided-view` module), seam B + seam-A panel-model item (`architecture-seams.md`).
`GuidedNavigator`/`PanelGeometry` are tested in the `comic-cutter` lib (no longer in the app repo);
here remains `ResolveViewerTypeTest` (COMIC levels).
