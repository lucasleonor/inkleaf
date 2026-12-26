---
topic: Library books grid — portrait-derived tile size in landscape
slug: library-grid-columns
status: complete
interview: ./interview.md
date: 2026-12-26
related: [docs/superpowers/plans/2026-12-26-library-grid-columns.md]
---

# Requirements summary — library grid columns

## Overview
The library books view on E-Ink is paginated; today its grid geometry is derived from the
available height with a fixed minimum of 3 columns, so landscape keeps few, huge tiles.
The user wants the tile size anchored to the portrait view (3 per row) and reused in
landscape, fitting as many columns as possible, with all leftover space distributed
evenly (between tiles and page borders, both axes) so no tile is ever partially visible.

## Confirmed requirements
- R1 · Portrait keeps a fixed 3 items per row (current proportions unchanged).
- R2 · The entry (tile) size is derived from the portrait view.
- R3 · Landscape does not keep 3 items; it reuses the portrait tile size (exactly) and
  fits as many items per row as possible; no upper cap on columns.
- R4 · Entries evenly spaced; no half-visible entry on the side.
- R5 · No half-visible entry at the bottom either (paginated E-Ink UI).
- R6 · On rotation the grid re-layouts immediately to the new orientation's geometry.
- R7 · Landscape tile width = exact portrait tile width; leftover row width is spread
  evenly between tiles and page borders (no dead right gap, no partial tile).
- R8 · Vertically the same: only complete rows per page; leftover height spread evenly
  between rows and top/bottom borders.

## Decisions & rationale
- D1 · Column count stays fixed at 3 in portrait — no user-adjustable setting for now
  ("drop 1, keep it fixed at 3").
- D2 · Scope = views reusing the library's E-Ink paginated flow — today only
  `LibraryScreen`. Series detail (`Adaptive(150.dp)` chapters) and groups/collections tabs
  (own fixed grids) stay as-is.

## Assumptions to validate
- (none open)

## Constraints
- E-Ink design language (flat, no animation); paginated UI: no clipped tiles, ever.
- Code/docs in English; no new user-visible strings needed (no new UI control).

## Out of scope / non-goals
- User-adjustable column-count setting; smartphone scroll path of the library grid;
  auto-smaller tiles for bigger devices (later discussion); other grids.

## Deferred / still open
- (none blocking)

## Deferred to planning (design / how)
- P1 · How to derive the portrait reference width inside the composable (e.g.
  `min(maxWidth, maxHeight)` of the content area).
- P2 · Grid mechanism for exact cell size + even leftover distribution on both axes
  (fixed-size cells + even arrangement, vs. adaptive cells).
- P3 · Exact helper formulas (portrait cell from portrait width; landscape column count;
  rows per page) and how portrait keeps its current 4.dp padding/gap look.

## Research topics (to investigate)
- (none)

## Readiness
**YES** — requirements are sufficient to start planning/design. All questions terminal,
auditor pass 1 done (its blocking items Q6/Q7 were answered by the user).

## Proposed doc updates
- `docs/superpowers/plans/2026-12-26-library-grid-columns.md` — fold this summary in
  (scope corrected to E-Ink pager path only).
