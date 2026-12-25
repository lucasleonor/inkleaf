# Robust Panel Detector — Design-Spec

**Date:** 2026-06-07
**Status:** approved (brainstorming)
**Reference:** replaces the projection-profile XY-cut in `guided-view`, which under-segments real (color) comic pages
(root-cause analysis 2026-06-07: default `gutterMaxInk=0.02` too strict →
page-wide merge panels → `zoomScale≈1` → "zoom shows the whole page"). Belongs to
[[komga-guided-comic-reader]] on branch `feat/guided-comic-reader`.

## Problem

The XY-cut was only tested against synthetic pages with perfectly pure-white 40px gutters.
On real pages (evidenced on Amazing Spider-Man 001, measured headless): as soon as art/text crosses a
gutter — especially the narrow **vertical** column gutters — the gutter run breaks, columns
merge into almost page-wide panels. Result in the reader: tapping a panel zooms to ~the
whole page.

## Goal

A robust, pure-Kotlin detector that reliably decomposes real comic pages with mixed panel layouts
into panels. **Interface unchanged:**
`PanelDetector.detect(page: RenderedPage, dir: ReadingDirection): List<PanelRect>` —
`ComicPageLoader` and `ComicReaderViewModel` stay untouched.

## Non-goals (YAGNI)

- No OpenCV/ML (seam B: pure Kotlin, host-testable).
- No perfect detection of arbitrarily slanted/overlapping artist layouts — such pages
  cleanly fall back to full-page (degenerate guard) instead of zooming wrongly.
- No re-tuning of the old XY-cut (discarded).

## Algorithm — Hybrid flood fill + Connected-Components

Input is the `RenderedPage` downscaled by `ComicPageLoader` to ~1000px width
(ARGB IntArray). Pipeline in small, individually pure & testable units:

1. **Binarization** (`ImageBinarization.kt`): luminance `0.299r+0.587g+0.114b`. Threshold
   **adaptive via Otsu** (histogram, maximizes inter-class variance) instead of fixed 128 →
   robust against tonal/color fluctuations. Result: `BooleanArray` "background (light)".

2. **Gutter flood fill / edge seed** (`GutterFill.kt`): BFS over connected
   background pixels, **seeded only from light pixels at the page edge**. Marks margin +
   inner gutter network. If a page edge is dark (a full-bleed panel reaches it),
   it is not seeded there → the panel is preserved. 4-connectivity.

3. **Connected components** (`RegionLabeling.kt`): label all **non-flooded** pixels
   (iterative two-pass or BFS labeling, 8-conn). Each component = a panel region
   enclosed by gutters; inner white areas/speech bubbles remain part of the panel
   (never reached by the edge flood). → bounding box per component.

4. **CC refinement** (`PanelDetector.kt`):
   - Discard mini-boxes below `minPanelAreaFraction` (e.g. < 1 % of page area)
     (text/logo fragments).
   - Merge contained/strongly overlapping boxes.
   - One unusually large component (> ~60 % of area) is scanned **once** with a light
     internal projection check for a clear white pass-through gutter and split
     if found (the hybrid part — catches thin inner gutters the flood missed).

5. **Reading order** (`ReadingOrder.kt`): group boxes into **row bands** (boxes with
   sufficient vertical overlap = one row), bands top→bottom, within a
   band left→right (LTR) resp. right→left (RTL). Returns ordered `List<PanelRect>`.

## Degenerate / fallback

The detector delivers **raw** panels (pure geometry). The UX decision is made by the
**degenerate guard in `ComicReaderViewModel`**: if the detector finds 0/1 panel **or**
a single panel covers > ~85 % of the page area → the page counts as fallback (full page,
no zoom, third-tap zones). Thus a "zoom to the whole page" never happens — even when
detection fails on a hard page.

## Bundled integration fixes (for correct end-to-end)

1. **Degenerate guard** (`ComicReaderViewModel`): `unitsAt`/panel adoption treats
   `panels.size < 2 || maxPanelAreaFraction > 0.85` as 1 unit (full page).
2. **Letterbox fix** (`ComicReaderScreen`): with `ContentScale.Fit` the portrait page is
   letterboxed on the sides (measured ~6.8 % bars per side at 1264px viewport). Tap offset
   **and** `transformOrigin` must be computed against the actually displayed image rect
   (from image aspect ratio vs. viewport), not against the viewport. Image aspect comes from
   `PageDetection.pageWidth/pageHeight` resp. the Coil intrinsic size.

## Components (cut)

| Unit | File (`guided-view`) | Task | pure? |
|---|---|---|---|
| `ImageBinarization` | `ImageBinarization.kt` | RenderedPage → background mask (Otsu) | yes |
| `GutterFill` | `GutterFill.kt` | edge-seed flood → flooded mask | yes |
| `RegionLabeling` | `RegionLabeling.kt` | component labeling → bounding boxes | yes |
| `ReadingOrder` | `ReadingOrder.kt` | boxes → reading order (LTR/RTL) | yes |
| `PanelDetector` | `PanelDetector.kt` | orchestration + CC refinement, same API | yes |

All pure Kotlin, individually host-testable. The old XY-cut code is removed.

## Data flow

```
RenderedPage → ImageBinarization(Otsu) → bgMask
  bgMask + page edge → GutterFill(edge-seed) → floodedMask
  !floodedMask → RegionLabeling → List<Box>
  → CC refinement (filter/merge/split) → ReadingOrder(dir) → List<PanelRect>
```

## Tests

**Synthetic page generator** (test helper in `guided-view/src/test`): builds a `RenderedPage`
from a spec (panel rects, gutter width, background color, optional: speech-bubble white islands,
full-bleed edges, "dirty" gutters with X % ink, JPEG-like noise).

**Committed regression tests (test-driven):**
- Clean 3×2 grid → 6 panels in correct LTR order.
- Vertical gutter with ~4 % ink (art crosses) → still separates (flood-fill strength).
- Speech bubble (white island in a panel) → stays **one** panel.
- Full-bleed panel to the page edge → preserved (not flooded into the margin).
- Blank page → empty list.
- Single-image page (1 panel ~full page) → 1 panel (guard ⇒ fallback).
- RTL → reversed order.
- Otsu threshold: light vs. dark page background → correct separation.

**Local real harness (gitignored, not in CI):** reads real pages from a local folder
(`guided-view/realpages/`, in `.gitignore`) — populated from the NAS cbz files (corpus:
`/mnt/nas/Manga/Comics/Marvel/The Amazing Spider-Man/Amazing Spider-Man 001…cbz`, 37 pages
~1988×3056 incl. one double page 3975×3056, mixed panel layouts). Downscales the page like
`ComicPageLoader` to ~1000px, runs `detect()` and writes overlay PNGs (panel boxes +
order numbers) for manual visual inspection. No copyright-protected pages in the repo.

## Cleanup / docs

- Old XY-cut removed; `PanelDetectorTest` adapted to the new behavior/generator
  (confidence/communication criterion: synthetic clear cases remain).
- Extend the `komga-guided-comic-reader` skill with the new detection (flood-fill/CC, Otsu) + degenerate guard +
  letterbox fix.
- `.gitignore`: add `guided-view/realpages/`.
