# Library grid — user zoom slider for book tile size

> **For agentic workers:** REQUIRED SUB-SKILL: use superpowers:subagent-driven-development
> (recommended) or superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Let the user change the size of the books in the library grid UI: a button in the
library header opens a pop-up with a slider (zoom in/out). The slider value is a simple
multiplier on top of the calculated tile size (the portrait-derived cell from
`EInkLibraryGridCalculator`, default = multiplier 1.0). The value is persisted and survives
app restarts. Rendering logic does not change — only size calculations. The grid still fits
as many books as possible per page without cropping, keeps the 4.dp minimum spacing, and
distributes leftover space evenly between items and borders (existing `FixedSizeMinGap` +
`Arrangement.SpaceEvenly` on the E-Ink paged grid).

**Branch:** `vibe/library-grid-zoom-slider` (off `origin/main`, which contains #64 + #65).
PR at the end. Stepwise commits, each green.

**Tech Stack:** Kotlin, Jetpack Compose, Room-backed `SettingsRepository` (string-keyed
settings, Float stored as string — same pattern as `novelFontSizeEm`), `EinkModal` +
`EinkSliderRow` (discrete notched slider, E-Ink-safe: tap/± only, no drag/fling), kotlin.test.

## Decisions

- **D1 — Persistence:** new `libraryGridZoom: Flow<Float>` (default `1.0f`) +
  `suspend fun setLibraryGridZoom(value: Float)` on `SettingsRepository`, Room key
  `"library_grid_zoom"` in `RoomSettingsRepository` (pattern copied from
  `novelFontSizeEm`/`setNovelFontSizeEm`). All test fakes of the interface get the new
  member.
- **D2 — Slider UI (confirmed):** `IconButton` with `AppIcons.GridView` in the library
  header actions (`HomeScreen`, next to the sync button) opens an `EinkModal` containing
  one `EinkSliderRow`: discrete steps `0.5x … 2.0x` in `0.1` steps (stepCount = 15),
  `position = ((zoom - 0.5f) * 10).roundToInt()`, value text like `x1.3`, landmarks at
  0.5 / 1.0 / 2.0. Every change is persisted immediately via `setGridZoom`. E-Ink design
  language applies (no animation, instant state swap).
- **D3 — Calculation-only change:**
  - E-Ink: `EInkLibraryGridCalculator` gets a `zoom: Float = 1f` constructor param.
    `cellWidth = (idealCell * zoom)` clamped to `min(rowMaxHeight, maxWidth - spacing)` and
    `>= 1.dp` — so at any zoom at least one full tile fits width AND height (no cropping),
    columns/rows derived exactly as today. At `zoom = 1f` the result is bit-identical to
    today (parity test). Rendering (`FixedSizeMinGap` + SpaceEvenly) untouched.
  - Smartphone scroll grid: **unchanged** (user decision: E-Ink only). The zoom button is
    only shown when `eink` is true; `SmartphoneScrollGridRenderer` ignores the zoom param.
- **D4 — Plumbing:** `LibraryGridRenderer.Render` gains `zoom: Float = 1f` (interface stays
  in root `ui/library`; implementations stay objects in `eink`/`smartphone` subpackages;
  the smartphone object ignores the param). `LibraryViewModel` exposes
  `gridZoom: StateFlow<Float>` + `fun setGridZoom(Float)`; `LibraryScreen`/`BrowseTab`
  pass it through to `libraryGridRenderer(eink).Render(...)`.
- **D5 — i18n:** new strings in `Strings.kt` interface + both packs (de + en): dialog
  title, slider label, button content description, (value formatting uses plain `x%.1f`).
- **D6 — Boy-scout English** (`.claude/rules/english-only-code.md`): every file touched by
  this PR must be fully English — including `HomeScreen.kt`, `SettingsRepository.kt`,
  `RoomSettingsRepository.kt` and the touched test files (they currently have German
  comments). Localization strings in `Strings.kt` are the allowed exception.
- **D7 — Pager guard:** when zoom shrinks the page count while the pager sits on a high
  page index, `pages[pageIndex]` can go out of range (hit in reverted #61) — guard with
  `pages.getOrElse(pageIndex) { emptyList() }` and reset to page 0 on zoom change.

## Scope

- In: library books grid on the **E-Ink paginated renderer only** (user decision), the
  header button + slider pop-up (visible only when `eink`), persistence, i18n, tests.
  Views that reuse `LibraryScreen` inherit the zoom automatically via the view model.
- Out: the smartphone scroll grid (stays fixed 3 columns), series detail and any other
  grid that does not use `LibraryGridRenderer`; changing the default tile size itself;
  per-orientation multipliers.

## Tasks (one commit each, main + tests together)

- [x] **T1 settings:** `libraryGridZoom` in `SettingsRepository` + `RoomSettingsRepository`
      + all test fakes (`SettingsViewModelTest`, `ReaderViewModelTest`,
      `EinkContextControllerTest`, `GroupsViewModelTest`, `RoomSettingsRepositoryTest`,
      `RoomSettingsRepositoryPluginConfigTest`) + English sweep of the touched files.
      Acceptance: full suite green.
- [x] **T2 calculator zoom:** `EInkLibraryGridCalculator(zoom)` clamp math + new tests in
      `EInkLibraryGridCalculatorTest` (zoom=1 parity, zoom>1 height/width clamp no-crop,
      zoom<1 more columns, degenerate). Acceptance: suite green.
- [x] **T3 plumbing:** `Render(..., zoom)` on the interface + both objects,
      `LibraryViewModel.gridZoom/setGridZoom`, `LibraryScreen`/`BrowseTab` pass-through,
      pager page-index guard, `LibraryGridRendererTest` still green. Acceptance: suite green.
- [x] **T4 UI:** header button (only when `eink`) + `EinkModal`/`EinkSliderRow` pop-up in
      `HomeScreen`, strings de+en, English sweep of `HomeScreen.kt`. Acceptance: suite green,
      commit, push, open PR.

## Risks & analysis

- Zoom > 1 must never crop: clamped by both height (`rowMaxHeight`) and width
  (`maxWidth - spacing`) — covered by tests.
- Pager page-index out-of-range after zoom change (see D7) — guarded.
- `EinkSliderRow` is integer-position based; float zoom is mapped to 15 discrete steps —
  no continuous drag, which is exactly the E-Ink-safe behavior required.
- Touched files with historical German comments get fully translated in the same PR
  (boy-scout rule), which makes the diff bigger but is mandated.

## Open questions

- None — resolved 2026-12-26: slider range **0.5x–2.0x in 0.1 steps**; zoom applies to the
  **E-Ink paginated grid only** (button hidden on smartphones, scroll grid unchanged).

## Outcome (2026-12-26)
- Commits on `vibe/library-grid-zoom-slider` (off main @ c04f768e): c8b0f90a plan,
  31e75267 settings (`libraryGridZoom`, Room key `library_grid_zoom`, default 1.0f),
  56dc23c3 calculator zoom (`minOf(idealCell*zoom, rowMaxHeight, maxWidth-spacing)`),
  20d3a228 plumbing (`Render(..., zoom)`, pager page-index guard, ViewModel
  `gridZoom`/`setGridZoom` clamped to 0.5f-2.0f), 76b00a6e UI (GridView button in library
  header, E-Ink only; EinkModal + EinkSliderRow 0.5x-2.0x step 0.1; strings de+en).
- Verified: `:app:testDebugUnitTest` 246/246 green, `:data:testDebugUnitTest` green,
  EInkLibraryGridCalculatorTest 18/18. Branch pushed; PR opened.
