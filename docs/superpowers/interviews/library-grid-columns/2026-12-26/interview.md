---
topic: Library books grid — portrait-derived tile size in landscape
slug: library-grid-columns
status: complete
started: 2026-12-26
updated: 2026-12-26
participants: [user (product owner)]
related: [docs/superpowers/plans/2026-12-26-library-grid-columns.md]
sources_consulted: [user statements 2026-12-26, app/src/main/kotlin/com/inkleaf/app/ui/library/LibraryScreen.kt]
---

# Interview — library grid columns

## Scope & goal
- **Subject:** tile sizing/column count of the library books grid across orientations.
- **Why / outcome:** today the library grid is a fixed 3-per-row; in landscape that wastes
  width (few, huge tiles). Wanted: portrait proportions stay 3-per-row as the size reference;
  landscape keeps tiles ≈ portrait size and fits as many per row as possible, with every tile
  fully visible and evenly spaced (the E-Ink UI is paginated — no tile may be cut off at the
  side or bottom).
- **Stakeholders:** user (decides); readers on phones and E-Ink tablets.
- **Definition of done (for this interview):** scope across screens, edge-case outcomes,
  and non-goals confirmed; every open question terminal.
- **Non-goals:** user-adjustable column-count setting (dropped by user for now);
  automatic smaller tiles for bigger devices (deferred to a later discussion);
  the smartphone scroll path of the library grid (user: "not a big deal on smartphone
  for now, let's focus on eink paginated").

## Requirements (confirmed)
- R1 · Portrait keeps a fixed 3 items per row (current proportions unchanged). · source: user 2026-12-26
- R2 · The entry (tile) size is derived from the portrait view. · source: user 2026-12-26
- R3 · Landscape does not keep 3 items; it reuses the portrait tile size or as close as
  possible and fits as many items per row as possible. · source: user 2026-12-26
- R4 · Entries are evenly spaced; no half-visible entry on the side. · source: user 2026-12-26
- R5 · No half-visible entry at the bottom either — the UI is paginated, so a full row must
  fit the available height. · source: user 2026-12-26
- R6 · On rotation the grid re-layouts immediately to the new orientation's geometry. · source: Q3
- R7 · In landscape the tile width stays exactly the portrait tile width; leftover row
  width is distributed evenly as gaps between tiles AND between the outer tiles and the
  page borders — no dead gap on the right, no partially visible tile. · source: Q6
- R8 · Vertically the same rule: keep the portrait tile size, show only as many complete
  rows as fit the page, and distribute the leftover height evenly between the rows and the
  top/bottom borders — no partial row at the bottom. · source: Q7

## Decisions
- D1 · Fixed at 3 (no user setting for column count) for now. — **why:** user dropped it
  ("We can drop 1 for now. Let's keep it fixed at 3"). · source: user 2026-12-26
- D2 · The portrait-derived sizing applies to the views reusing the library's E-Ink
  paginated flow — today only `LibraryScreen`. Series detail (Adaptive 150.dp chapters)
  and the groups/collections tabs (own fixed grids) stay as-is for now. — **why:** user
  Q1 + recon 2026-12-26. · source: Q1

## Assumptions (to validate)
- (none — A1 resolved by Q5: E-Ink paginated path only; smartphone scroll path deferred)

## Constraints
- (none beyond R4/R5)

## Out of scope
- User-adjustable column count / settings UI / new setting key. · source: D1
- Auto-smaller tiles for bigger devices — separate later discussion. · source: user 2026-12-26

## Research topics (deferred)
- (none)

## Deferred to planning (design / how)
- P1 · How to derive "portrait width" inside the composable (e.g. min of content
  width/height) — mechanism, not requirement. · serves: R2
- P2 · Grid-cells mechanism that yields "as many columns as fit at ≈ portrait cell size
  with even spacing and no partial cell" (mechanism choice). · serves: R3, R4
- P3 · E-Ink landscape corner case: if a portrait-sized row does not fit the available
  height, columns must grow (smaller tiles) to keep R5 — combine with R3 how? · serves: R3, R5

## Open questions

| ID  | Theme    | Question      | Status   | Parent | Notes                |
|-----|----------|---------------|----------|--------|----------------------|
| ID  | Theme    | Question      | Status   | Parent | Notes                |
|-----|----------|---------------|----------|--------|----------------------|
| (all questions terminal — see log) | | | | | |

## Interview log

### Q1 · scope — which grids reuse the library format
- **Answer (confirmed):** Recon (2026-12-26) + user check: groups/collections tabs use
  2:3 `CollageTile` with their own fixed columns (4/3 via `TileViewMode`); `GroupBrowseRoute`
  uses the same 2:3 `SeriesTile` but a plain `GridCells.Fixed(3)` scroll grid — NOT the
  E-Ink pager; `SeriesDetailScreen` uses `ChapterTile` with `GridCells.Adaptive(150.dp)` —
  a different format. Only `LibraryScreen` has the E-Ink paginated flow
  (`HorizontalPager` + computed columns).
- **Captured as:** D2 — scope = views reusing the library E-Ink paginated flow (today:
  `LibraryScreen` only). Series detail and the groups/collections tabs stay as-is.
- **Spawned:** none.

### Q7 · fit rule — bottom/vertical leftover in landscape
- **Answer (confirmed):** (b) — keep the exact portrait tile size and show only complete
  rows, but distribute the leftover height evenly between rows and top/bottom borders
  ("same as previous answer").
- **Captured as:** R8.
- **Spawned:** none. User also said: "I am leaving now so just go for it and I'll review
  later" → remaining planning gates run without further check-ins.

### Q6 · fit rule — side/horizontal leftover in landscape
- **Answer (confirmed):** (a) exact portrait tile width wins (first said b, then corrected
  to a) — but NOT with a leftover gap on the right: the page distributes the leftover
  width evenly between the books and the borders ("the page should make the space even
  between books and borders").
- **Captured as:** R7.
- **Spawned:** Q7.

### Q2 · outcome — landscape pain / desired outcome
- **Answer (confirmed):** Yes — today landscape shows few huge tiles; the wanted outcome is
  seeing more books at once in landscape.
- **Captured as:** R3 rationale.
- **Spawned:** Q4.

### Q3 · edge — rotation
- **Answer (confirmed):** Yes — on rotation the grid re-layouts immediately to the new
  orientation.
- **Captured as:** R6.
- **Spawned:** none.

### Q4 · edge — very wide landscape
- **Answer (confirmed):** Yes — "as many as possible", no upper cap on columns.
- **Captured as:** R3 (no cap).
- **Spawned:** none.

### Q5 · scope — which library paths
- **Answer (confirmed):** Focus on the **E-Ink paginated** view; the smartphone scroll path
  is not a big deal for now.
- **Captured as:** scope narrowed to the E-Ink pager path of `LibraryScreen`; smartphone
  scroll grid = deferred/low priority. R5 becomes the primary driver.
- **Spawned:** none.

## Audit log

### 2026-12-26 · pass 1 (ai-agents:interview-auditor)
- **Contradictions:** C1/C2 — plan doc + A1 said "both library paths in scope" while the
  user's Q5 answer says E-Ink paginated only. Resolved by updating plan scope + A1
  (E-Ink pager path only).
- **Ambiguities:** "as close as possible" (R3), "as many as possible" (R3), derivation of
  portrait size (R2), "immediately" (R6).
- **Gaps:** non-integer column handling (G1), success metric (G2), R3-vs-R5 tension (G3),
  2:3 aspect in landscape (G5).
- **Implied-but-unasked:** cached vs recomputed portrait size; priority order among
  exact size / max columns / no clipping; minimum tile size (current cap 10 columns);
  spacing fixed vs adjustable; rotation timing.
- **Actions:** added blocking Q6 (side fit rule) and Q7 (bottom fit vs portrait size); Q4
  already answers "no column cap"; rest parked to planning (P1–P3).
