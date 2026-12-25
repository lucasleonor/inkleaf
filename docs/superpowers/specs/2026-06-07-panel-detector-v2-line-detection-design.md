# Panel detector v2 — axis-parallel frame lines + bubble filter — Design-Spec

**Date:** 2026-06-07
**Status:** approved (brainstorming)
**Reference:** extends the flood-fill/CC detector (`2026-06-07-robust-panel-detector-design.md`). Belongs to
[[komga-guided-comic-reader]], branch `feat/guided-comic-reader`.

## Problem (evidenced on device)

The flood-fill detector only separates via **white gutters**. Black-bordered, tightly packed
panels (e.g. Red Hood) without whitespace merge into **page-wide horizontal bands** → `wN≈1.0` →
`fitScale≈1` → "zoom shows the whole page". Additionally, some **speech bubbles are wrongly detected
as panels**.

**Baseline measurement** (current detector, 300+ random pages from `/mnt/nas/Manga/Comics`,
diverse comics): **41 % of pages → 1 panel (fallback, no zoom)**, 59 % ≥2 panels, median 2,
outliers up to 24 panels (over-segmentation). Many of the 1-panel pages are real splash/covers, but
a considerable part is the black-frame under-segmentation.

## Goal

Separate panels reliably even without white gutters (black-bordered/dense layouts), never count speech bubbles
as panels, reduce over-segmentation outliers. **Interface unchanged:**
`PanelDetector.detect(page, dir): List<PanelRect>`. Pure Kotlin, host-testable.

## Non-goals (YAGNI)

- No full-angle line detection — only **axis-parallel (0°/90°)**. Slanted panels → bounding box
  (the zoom is axis-parallel anyway).
- No ML/OpenCV.
- No perfect separation of pathological artist layouts — such pages may fall back to full page
  (degenerate guard) instead of zooming wrongly.

## Algorithm (extension of the existing pipeline)

Unchanged: Otsu binarization → edge-seed gutter flood → connected components → filter/merge →
reading order. **New**, between CC and reading order:

1. **Frame-line split** (`BorderLineSplit.kt`, pure): For each component that is too large
   (e.g. > 50 % page width **and** > 50 % page height, or a page-wide band), recursively search for
   **strong continuous axis-parallel frame lines** and cut there:
   - Edge/ink profile per row/column **within** the component's bbox (Sobel-like
     gradient or dark density).
   - A **horizontal frame line** = a row band that is continuously dark/edgy over a large share (e.g. ≥ 80 %)
     of the component's width (Hough accumulator at 0°). Vertical analogous (90°).
   - Cut at the strongest line → two sub-rectangles → recurse (depth-limited, min panel size).
   - Separates black-bordered neighbor panels (the shared frame line is detected and cut).

2. **Speech-bubble/false-positive filter** (`PanelDetector`): A box is discarded when it is
   **small** (e.g. < 6 % of page area) **and fully contained in a larger box**
   (bubble = light island in the panel) — in addition to the min-area filter and contained merge. Optional:
   very high background (white) ratio in the box as an additional bubble indicator.

3. **Dampen over-segmentation:** merge/discard too-small/numerous fragments so that
   outliers (24 panels) disappear; a deterministic upper limit per page is **not** required, but
   mini fragments below min-area are dropped.

## Components (cut)

| Unit | File (`guided-view`) | Task | pure? |
|---|---|---|---|
| `BorderLineSplit` (new) | `BorderLineSplit.kt` | recursively split a component at H/V frame lines | yes |
| `PanelDetector` (extended) | `PanelDetector.kt` | pipeline + bubble filter + split integration | yes |
| existing | `ImageBinarization`/`GutterFill`/`RegionLabeling`/`ReadingOrder` | unchanged | yes |

`BorderLineSplit` needs the binarized/edge info of the region → gets the `RenderedPage`
(or the dark mask) + the box, works on that. Pure, host-testable.

## Validation — acceptance gate (300-image sample)

`RealPageHarness` (extended/script): pulls **300 random pages** from `/mnt/nas/Manga/Comics`
(every comic touched, random inner pages), scaled to ~1000px, into gitignored
`guided-view/realpages/sample300/`. Run the detector on them → overlays + **statistics** (panels/page distribution,
fallback share, outliers). **Before/after:**
- Before (flood-fill): 41 % fallback.
- After goal: significantly less fallback on **real** multi-panel pages, no bubble FPs in the
  visual check, no 20+ outliers. (Real splash/covers stay 1 panel — correct.)
- Manual visual inspection of a selection of overlays (incl. the bubble/black-frame cases).

## Tests (test-driven, committed synthetic)

- **Black-bordered 2×2 grid without white gutter** (panels separated by 4px dark lines) → 4 panels.
- **Page-wide band with an inner vertical frame line** → 2 panels (core Red Hood case).
- **Speech bubble** (light island with "text" ink inside the panel) → **no** own panel.
- **White-gutter grid** stays correct (no regression).
- **Full-bleed** stays preserved.
- `BorderLineSplit` unit tests: finds the strongest H/V line, cuts correctly, recursion terminates,
  does **not** split when no clear line is present (no over-splitting of artwork).

## Cleanup / docs

- Extend the `komga-guided-comic-reader` skill with the line-split stage + bubble filter.
- The "internal split" originally deferred as YAGNI is implemented here (rationale:
  device test showed black-frame under-segmentation).
