# Library grid — portrait-derived tile size, landscape fits as many as possible

> **For agentic workers:** REQUIRED SUB-SKILL: use superpowers:subagent-driven-development
> (recommended) or superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** In the library books view's E-Ink paginated grid (`LibraryScreen`, eink path),
anchor the tile size to the portrait view: portrait keeps a fixed 3 columns per row
(unchanged). In landscape the tile keeps the exact portrait size, as many columns as fit
per row are used, and all leftover space is distributed evenly between tiles and the
page borders on both axes — so no tile is ever partially visible on the side or the
bottom of a paginated page.

**Architecture:** Pure geometry helpers next to the existing `einkCellWidth` /
`einkRowsForHeight` / `einkGridColumns` in `LibraryScreen.kt` (JVM-unit-testable), used by
the `BoxWithConstraints` block of the E-Ink pager path. Portrait reference width =
`minOf(maxWidth, maxHeight)` of the content area (rotation swaps the axes, so the shorter
side is what portrait width would be). Portrait path stays byte-for-byte the current
behavior; only the landscape branch changes: `GridCells.FixedSize(portraitCell)` (exact
tile size) + `Arrangement.SpaceEvenly` on both axes (even gaps incl. borders), columns and
rows per page computed by the helpers.

**Compose semantics verified against foundation 1.7.5 sources** (gradle cache):
`Arrangement.SpaceEvenly.spacing == 0.dp`, and `GridCells.FixedSize(size)` computes
`cellCount = (availableSize + spacing) / (cellSize + spacing)` with every cell exactly
`size`, remainder left to the arrangement. Under `SpaceEvenly` that is
`cellCount = availableSize / cellSize` and `SpaceEvenly.arrange` splits the leftover into
`cellCount + 1` equal gaps including both edges — exactly R7. The grid's available width is
its constraints width minus its own contentPadding (the pager page's `Modifier.padding`
already shrinks the constraints).

**Tech Stack:** Kotlin, Jetpack Compose (`LazyVerticalGrid`, `GridCells.FixedSize`,
`Arrangement.SpaceEvenly`, `HorizontalPager`), `Dp` math, kotlin.test unit tests.

## Requirements (from interview 2026-12-26, docs/superpowers/interviews/library-grid-columns/)
- R1 portrait fixed 3/row · R2 tile size derived from portrait · R3 landscape = exact
  portrait tile size, as many columns as fit, no cap · R4 even spacing, no partial tile
  on the side · R5 no partial tile at the bottom (paginated) · R6 immediate re-layout on
  rotation · R7 leftover row width spread evenly between tiles and side borders · R8
  leftover page height spread evenly between rows and top/bottom borders · R9 (user
  review of commit 0250b885: "portrait has a big space at the bottom"): R8 applies to
  portrait too — vertical leftover distributed evenly, no big bottom gap. Horizontal in
  portrait stays as-is (3 columns fill the row exactly).
- Scope (D2): only the E-Ink paginated flow — today only `LibraryScreen`. Smartphone
  scroll path, series detail (`Adaptive(150.dp)`), groups/collections tabs: unchanged.
- Dropped/non-goals: user-adjustable column setting; bigger-device auto-sizing (later
  discussion); smartphone scroll path.

## Global Constraints
- Code-facing artifacts in English; no new user-visible strings (no new UI control).
- E-Ink design language: no animation; re-layout on rotation is an instant state swap.
- Portrait rendering must remain pixel-identical to today (current proportions are good).
- Hard invariant: a paginated page never shows a partially visible tile (side or
  bottom).
- Unit-test all geometry math (extend `LibraryEinkGridTest`).

## Design decisions
- D3 · Degenerate corner: if at the exact portrait cell size not a single 2:3 row fits the
  available page height (very wide, short landscape), fall back to the existing
  height-driven column growth (`einkGridColumns` + `GridCells.Fixed` + `spacedBy`) so the
  page still shows complete rows. Rationale: R5/R8 (no clipping, ever) outranks R7 in that
  corner.
- D4 · Landscape main path: `GridCells.FixedSize(portraitCell)` +
  `Arrangement.SpaceEvenly` on both axes. Chunking column count uses the same formula
  Compose uses under `SpaceEvenly` (spacing = 0): `landscapeColumnsForCell(gridWidth, cell) =
  (gridWidth / cell).toInt().coerceAtLeast(1)`. In landscape the pager page drops its
  horizontal `padding(4.dp)` so `SpaceEvenly` owns the edge gaps too (R7 literally: even
  between books and borders); the bottom `contentPadding` (nav-bar inset) stays.
- D5 · Portrait branch (`maxWidth <= maxHeight`): keep `GridCells.Fixed(columns)` +
  horizontal `Arrangement.spacedBy(4.dp)` + the existing 4.dp page padding exactly as
  today (cell size unchanged), but vertical arrangement = `Arrangement.SpaceEvenly`
  (R9, supersedes the old "pixel-identical" reading of R1 — the user explicitly asked for
  the even vertical distribution in portrait after seeing the bottom gap on 0250b885).
- D6 · Pinned helper signatures (tests are written against these):
  - `internal fun portraitCellWidth(portraitRefWidth: Dp, pagePadding: Dp, columns: Int, spacing: Dp): Dp`
    — the exact cell width one column gets in portrait: `einkCellWidth(portraitRefWidth - pagePadding, columns, spacing)`.
  - `internal fun landscapeColumnsForCell(gridWidth: Dp, cellWidth: Dp): Int` — `(gridWidth / cellWidth).toInt().coerceAtLeast(1)`.
  - `internal fun einkCellFitsHeight(cellWidth: Dp, availableHeight: Dp, spacing: Dp): Boolean` — `cellWidth * 3f / 2f + spacing <= availableHeight` (2:3 tile + one gap fits a page).
  - Existing `einkCellWidth`, `einkRowsForHeight`, `einkGridColumns` stay unchanged (legacy path + D3 fallback).

## File Structure
- `app/src/main/kotlin/com/inkleaf/app/ui/library/LibraryScreen.kt` — modify the eink
  pager branch of `BrowseTab` + add pure helpers (e.g. `portraitCellWidth`,
  `landscapeColumnsForCell`); keep `einkCellWidth`/`einkRowsForHeight`; `einkGridColumns`
  stays as the D3 fallback.
- `app/src/test/kotlin/com/inkleaf/app/ui/library/LibraryEinkGridTest.kt` — extend with
  tests for the new helpers and invariants (portrait unchanged, exact cell in landscape,
  max columns, complete rows, even distribution, D3 fallback, rotation via min(w,h)).
- Docs: this plan + the interview folder are the records; no spec change needed.

## Tasks
- [x] **Task 1 (test-writer): geometry unit tests.** Extend
  `app/src/test/kotlin/com/inkleaf/app/ui/library/LibraryEinkGridTest.kt` with tests for
  the pinned helpers (D6), written from THIS plan (not from code): portrait cell =
  `(min(w,h) - 8.dp - 2*4.dp) / 3`; landscape columns = `floor(gridWidth / cell)` at
  exact portrait cell (e.g. phone 360x640 portrait cell ≈ 114.67dp → landscape 640 wide:
  floor(632/114.67) = 5); `einkCellFitsHeight` true/false edges; invariants: no partial
  tile (columns*cell <= gridWidth), complete rows only, D3 fallback triggers when one row
  does not fit. Keep all existing `LibraryEinkGridTest` tests untouched and green.
- [x] **Task 2 (implementer): helpers + landscape branch.** Add the three pinned helpers
  to `LibraryScreen.kt`; in the eink `BoxWithConstraints` branch on
  `maxWidth <= maxHeight` (portrait → current code untouched, D5) vs landscape
  (D4: `portraitCell = portraitCellWidth(minOf(maxWidth, maxHeight), 8.dp, GRID_COLUMNS,
  4.dp)`; if `einkCellFitsHeight(portraitCell, availableHeight, spacing)` → columns =
  `landscapeColumnsForCell(gridWidth, portraitCell)`, `GridCells.FixedSize(portraitCell)`,
  `Arrangement.SpaceEvenly` both axes, pager page horizontal padding 0; else D3 legacy
  fallback). rows via `einkRowsForHeight`; pages chunked `rows * columns` as today.
  Non-eink path unchanged. Make Task 1 tests + all existing tests pass; assemble
  (`./gradlew :app:testDebugUnitTest --tests '*LibraryEinkGrid*'`, `:app:assembleDebug`).
- [x] **Task 3 (reviewer + verify):** reviewer PASS on all 7 criteria (2026-12-26);
  `:app:testDebugUnitTest` full suite green (243 tests, 0 failures; LibraryEinkGridTest
  17/17). Visual on-device check (emulator/Boox portrait+landscape) still open — see Next.

## Refactor (user proposal 2026-12-26): split calculation from rendering — DONE

- R10 · One unified size calculation for BOTH orientations (no landscape/portrait branch):
  ideal cell = today's portrait size (portrait available width, 3 fixed items + 4.dp
  spacing/edges); clamp to the max cell whose 2:3 row (+4.dp) fits the available height in
  any orientation; rendering fits as many items per row/column as possible at that size,
  even spacing with min 4.dp between items.
- D8 (implemented): pure `internal fun libraryGridLayout(maxWidth, maxHeight, bottomInset,
  spacing, portraitColumns): LibraryGridLayout(cellWidth, columns, rows)` with
  `portraitWidth = minOf(maxWidth, maxHeight)`,
  `idealCell = (portraitWidth - (portraitColumns+1)*spacing)/portraitColumns`,
  `maxCell = (portraitWidth - bottomInset - spacing)/(3f/2f)` (binding height of both
  orientations), `cellWidth = min(idealCell, maxCell).coerceAtLeast(1.dp)`,
  `columns = ((maxWidth - spacing)/(cellWidth + spacing)).toInt().coerceAtLeast(1)`,
  `rows = ((maxHeight - bottomInset - spacing)/(cellWidth*1.5f + spacing)).toInt().coerceAtLeast(1)`;
  custom `internal class FixedSizeMinGap(size, minGap) : GridCells` (count =
  `max(1, (availableSize - gapPx)/(sizePx + gapPx))`, cells exactly `sizePx`, equals/hashCode)
  so the grid's column count equals the chunking count and gaps never drop below 4.dp;
  rendering: pager without horizontal padding, `LazyVerticalGrid(FixedSizeMinGap(cell, spacing),
  SpaceEvenly, SpaceEvenly)`, pages chunked `rows*columns`. Old portrait/landscape/D3 branches
  and helpers removed; non-eink path unchanged.
- Tasks 5–7 done: tests rewritten (14/14 in LibraryEinkGridTest), reviewer PASS, commits
  254d3e44 (refactor), 71bd43cb (test fix), 1529f6a5 (dead-helper removal).
  Full `:app:testDebugUnitTest` 240/240 green. Portrait parity verified numerically:
  360.dp width → cell 344.dp/3, 3 columns, 4 gaps of 4.dp — pixel-identical to pre-feature.

## Restructure (user request 2026-12-26, second round) — 3 steps, one commit each

Scope note: "all comments in English" is applied to the library feature files
(`app/src/main/kotlin/com/inkleaf/app/ui/library/**` and their tests), not the whole repo.

- [x] **Step 1 (commit fe53bd57): English comments.** Translate all German comments/KDoc in
  `ui/library/LibraryScreen.kt` and `ui/library/LibraryEinkGridTest.kt` to English.
  No logic change; build + tests stay green. (Test backtick names stay — identifiers, not
  comments.) Missed German comments in `LibraryViewModel.kt` were caught and translated in
  the step-3 commit (9592c5c).
- [x] **Step 2 (commit 62a35bf6): calculation helper class.** New
  `ui/library/LibraryGridCalculator.kt`: `LibraryGridLayout(cellWidth, columns, rows)` data
  class + `internal class LibraryGridCalculator` with `calculate(maxWidth, maxHeight,
  bottomInset)` (spacing = 4.dp, portraitColumns = 3 as constants/defaults) implementing the
  pinned D8 math; move `einkCellWidth`/`einkRowsForHeight`/`einkGridColumns` there (same
  package + internal, so tests keep working). `LibraryScreen.kt` drops the moved code and
  calls the calculator. Tests: all 14 grid tests move to `EInkLibraryGridCalculatorTest.kt`
  (delete `LibraryEinkGridTest.kt`), the 6 layout tests rewritten to the class API
  (`LibraryGridCalculator().calculate(...)`), the 8 legacy-helper tests unchanged apart from
  the file move. English KDoc. Build + full suite green, commit.
- [x] **Step 3 (commit 9592c5c): sealed renderer interface.** New `ui/library/LibraryGridRenderer.kt`:
  `internal sealed interface LibraryGridRenderer` with one `@Composable fun Render(series,
  localSeriesIds, onOpenSeries, onLongClick, modifier)`; implementations
  `EinkPagedGridRenderer` (BoxWithConstraints + calculator + HorizontalPager +
  `FixedSizeMinGap` [moved here] + SpaceEvenly) and `SmartphoneScrollGridRenderer`
  (GridCells.Fixed(3) scroll grid, unchanged); pure selector
  `internal fun libraryGridRenderer(eink: Boolean): LibraryGridRenderer`. `LibraryScreen`
  delegates the Content grid to `libraryGridRenderer(eink).Render(...)`. Test: new
  `LibraryGridRendererTest.kt` asserting the selector returns the right implementation per
  `eink` flag. Build + full suite green, commit.
  Done: commit 9592c5c contains main + test in one commit; full suite 242/242 green
  (LibraryGridCalculatorTest 14, LibraryGridRendererTest 2), all library-package comments
  now English.

## Restructure follow-up (user request 2026-12-26, third round) — package split, done in 05eb1bef

- One package per device logic: `ui/library/eink/` (`EInkLibraryGridCalculator` +
  `LibraryGridLayout` + helpers, `EinkPagedGridRenderer` object, `FixedSizeMinGap`) and
  `ui/library/smartphone/` (`SmartphoneScrollGridRenderer` object). The
  `LibraryGridRenderer` interface + `libraryGridRenderer(eink)` selector stay in the
  root `ui/library` package; the interface is no longer `sealed` (implementations live
  in other packages now).
- `EinkPagedGridRenderer` lost its `eink` constructor param (always `true` there;
  `pagerFlingBehavior(pagerState, eink = true)` is hardcoded) and both renderers are
  now `object` singletons, so the selector returns `EinkPagedGridRenderer` /
  `SmartphoneScrollGridRenderer` directly.
- Tests mirror the layout: `EInkLibraryGridCalculatorTest` moved to
  `ui/library/eink/` (same package, no imports needed); `LibraryGridRendererTest` stays
  in root and now asserts `assertSame` against the singleton objects.
- Verified: `:app:testDebugUnitTest` 242/242 green (eink calculator 14, renderer 2),
  pushed to `vibe/library-grid-portrait-size-landscape` (PR #64).

## Follow-up (review of 0250b885)
- [x] **Task 4 (implementer): portrait vertical SpaceEvenly (R9/D5-update).** In
  `EinkPageLayout` add a `verticalSpaceEvenly: Boolean` (or equivalent); portrait branch =
  legacy cells + horizontal `spacedBy` + padding 4.dp + **vertical SpaceEvenly**; D4
  landscape main keeps SpaceEvenly on both axes; D3 fallback keeps `spacedBy` on both.
  Rendering: `verticalArrangement = if (layout.verticalSpaceEvenly) Arrangement.SpaceEvenly
  else Arrangement.spacedBy(spacing)`. Acceptance: build green, 17/17 LibraryEinkGridTest
  green, full `:app:testDebugUnitTest` green, reviewer PASS, portrait cell size unchanged
  (horizontal untouched). Commit on the same branch `vibe/library-grid-portrait-size-landscape`.

## Outcome (2026-12-26)
- `LibraryScreen.kt`: helpers `portraitCellWidth`, `landscapeColumnsForCell`,
  `einkCellFitsHeight` added; eink pager path branches portrait (legacy, unchanged) /
  landscape main (D4: exact portrait cell, `FixedSize` + `SpaceEvenly`, max columns, page
  padding 0) / landscape degenerate fallback (D3, legacy). Non-eink path untouched.
- `LibraryEinkGridTest.kt`: +9 tests (17 total, all green). Full `:app:testDebugUnitTest`
  243/243 green. Reviewer gate: PASS on all criteria.

## Risks & analysis (Gate 4)
- **Compose spacing semantics — RESOLVED:** verified in foundation 1.7.5 sources:
  `SpaceEvenly.spacing == 0.dp`, `FixedSize` uses `availableSize / cellSize` → the D6
  formula matches Compose exactly (see Architecture). Remaining risk is Dp-vs-px rounding
  at the boundary; acceptable (same as existing helpers).
- **Pager page padding:** landscape drops the horizontal 4.dp page padding so
  `SpaceEvenly` owns edge gaps (D4); portrait keeps it (D5).
- **Regression risk to portrait:** zero — portrait branch is untouched (R1).
- **Existing tests:** `LibraryEinkGridTest` covers the old helpers; keep them green
  (helpers unchanged) and add new ones alongside.

## Open questions
- (none — interview complete; user said "go for it, review later")
