# Design: Chapter view list ↔ tile grid (globally persisted)

**Date:** 2026-06-07
**Status:** Approved (brainstorming)
**Affects:** Series detail view (`SeriesDetailScreen`), settings persistence, i18n

## Problem & goal

The series detail view currently shows the chapters as a pure text list
(`ChapterRow`) under a **collapsible** chapter header. Two deficits:

1. Collapsing/expanding the chapter list is superfluous — it never makes sense
   to hide the chapters.
2. Many chapters have their own cover that remains unused.

Goal: a **list ⇄ tile-grid toggle**. In tile mode, each chapter
shows its own cover in an adaptive grid, with status/action icons as
**corner overlays**. The chosen mode applies **globally** and is persisted like the other
settings.

## Non-goals (YAGNI)

- No per-series mode switch (global only).
- No change to list mode (`ChapterRow` stays functionally unchanged).
- No new cover abstraction in `domain` (see seam-A note).
- No animation on the toggle/grid (E-Ink, ghosting).

## Architecture overview

```
SettingsRepository (domain)  ── chapterViewMode: Flow<String>  ("LIST"|"GRID")
        ↓
RoomSettingsRepository (data) ── Key "chapter_view_mode", Default "LIST"
        ↓
SettingsViewModel (app)      ── StateFlow<String> + setChapterViewMode(mode)
        ↓
SeriesDetailScreen           ── reads mode, renders ONE LazyVerticalGrid:
                                 LIST → ChapterRow (full-span)
                                 GRID → ChapterTile (adaptive cell)
```

## Components in detail

### 1. Setting `chapterViewMode`

Exactly the existing `webtoonOverlapPercent` pattern:

- **`SettingsRepository`** (domain): `val chapterViewMode: Flow<String>` +
  `suspend fun setChapterViewMode(mode: String)`.
- **`RoomSettingsRepository`** (data): key constant `KEY_CHAPTER_VIEW_MODE =
  "chapter_view_mode"`. Flow: `dao.observe(KEY).map { it ?: "LIST" }`. Setter:
  `dao.put(SettingEntity(KEY, mode))`. **No** Room schema migration needed —
  the `settings` table is generic (key/value).
- **`SettingsViewModel`** (app): `val chapterViewMode =
  settings.chapterViewMode.stateIn(viewModelScope, Eagerly, "LIST")` +
  `fun setChapterViewMode(mode: String)`.

Value is a string (`"LIST"`/`"GRID"`), consistent with the other settings
(themeMode, displayMode are also string enums). Default `"LIST"` =
today's behavior.

### 2. header refactor — collapse out, toggle in

`ChaptersSectionHeader`:

- **Removed:** `expanded`/`onToggle` parameters, the `clickable` on the row,
  the `ExpandLess`/`ExpandMore` icon logic.
- **Removed in `SeriesDetailContent`:** the `chaptersExpanded` state, the
  `AnimatedVisibility` wrappers around the chapter list. Chapters are always visible.
- **New:** on the right in the header row (where the expand icon was) a
  **toggle `IconButton`**: `Outlined.ViewList` when currently GRID (tap → LIST),
  `Outlined.GridView` when currently LIST (tap → GRID). 24dp, `onSurface`.
  contentDescription localized.

### 3. ONE LazyVerticalGrid instead of LazyColumn

Important: `LazyVerticalGrid` must **not** be nested in a `LazyColumn`
(double scrolling). Solution: the entire detail screen becomes **one**
`LazyVerticalGrid(GridCells.Adaptive(minSize = 150.dp))`:

- **Hero card** → `item(span = { GridItemSpan(maxLineSpan) })` (full width).
- **Chapter header** → `item(span = full)`.
- **LIST mode:** each `ChapterRow` as `item(span = full)` + `HorizontalDivider`.
  Existing `ChapterRow` reused unchanged.
- **GRID mode:** each `ChapterTile` as a normal cell (`items(books)`),
  spacing `EinkTokens.tileGap` (8dp), padding `screenPadding`.

`GridCells.Adaptive(150.dp)` yields on 1264px @ ~1.875 density (≈674dp width)
around 4 columns and scales robustly to other devices.

### 4. New composable `ChapterTile`

Signature analogous to `ChapterRow` (same callbacks/state):

```
ChapterTile(
    book: Book,
    coverUrl: String?,          // "${baseUrl}books/${remoteId}/thumbnail"
    isSelected: Boolean,
    showBookmark: Boolean,
    isLocal: Boolean,
    isDownloading: Boolean,
    onOpen, onDownload, onRemoveDownload, onSetRead(Boolean),
)
```

Structure:

- **`Column`**, whole tile on `surfaceVariant` when `isSelected` (else
  `surface`) — same selection language as `ChapterRow`.
- **Cover `Box`**: `FilteredAsyncImage` (E-Ink color filter via `LocalImageFilter`),
  `aspectRatio(2f/3f)`, `ContentScale.Crop`, 1.5dp `outlineVariant` border,
  radius `EinkTokens.tileRadius` (10dp). URL built like the existing series cover
  (`SeriesHeroCard` pattern).
  - **Corner overlays — high-contrast on every Kaleido cover:** no bare icon,
    but an **opaque chip** — `surface` background + 1.5dp `outlineVariant` border,
    radius 6dp, **Outlined** icon ~18dp `onSurface`.
    - **top-right** (`Alignment.TopEnd`): stacked vertically — bookmark
      (`Outlined.Bookmark`, when `showBookmark`) on top, checkmark (`Outlined.Check`,
      when `readCompleted`) below. Only what applies.
    - **bottom-right** (`Alignment.BottomEnd`): action chip, 36dp touch target —
      `isDownloading` → spinner (`LoadingIndicator`); `isLocal` → `Outlined.Delete`
      (`onRemoveDownload`); otherwise `Outlined.CloudDownload` (`onDownload`).
- **Title row** below the cover: number bold + title, `bodySmall`, max. 2 lines,
  `TextOverflow.Ellipsis`, `onSurface`. Bold when `isSelected`.
- **Gestures:** tap = `onOpen`; long-press = `EinkActionMenu` with
  read/unread (identical to `ChapterRow`).

### 5. i18n (DE + EN, real umlauts)

New `Strings` keys:

- `chapterViewSwitchToGrid` — DE "Grid view" / EN "Grid view"
  (contentDescription when currently list).
- `chapterViewSwitchToList` — DE "List view" / EN "List view"
  (contentDescription when currently grid).

Existing keys (`download`, `removeDownload`, `resumeHere`, `statusRead`,
`markRead`, `markUnread`) are reused in `ChapterTile`.

## Seam-A note (accepted consistency)

The cover URL is built in the UI from `serverConfig.baseUrl`
(`"${baseUrl}books/${remoteId}/thumbnail"`) — Komga-specific URL schema.
This **mirrors 1:1** the already existing series cover pattern in
`SeriesHeroCard`. Deliberate decision: consistency with the existing code
instead of a new cover abstraction in `domain`. If the per-book cover fetch
is needed source-agnostically later, that is a separate refactor along seam A
(`source-extensibility.md`, recipe A) — not part of this spec.

## Testing

- **Unit (test-driven, first):** `RoomSettingsRepository` — `chapterViewMode` returns
  default `"LIST"` with no value set; after `setChapterViewMode("GRID")` the
  flow returns `"GRID"`. (Pattern like existing settings tests.)
- **E2E:** Screenshot of the detail view in list mode, toggle, screenshot in
  tile mode — against the local test Komga (emulator `eink_test`,
  1264×1680@300). Verified: toggle switches, cover + corner overlays visible,
  persistence across re-open.

## E-Ink conformity (checklist)

- Tokens from `EinkTokens`/`colorScheme`, no magic values.
- **Outlined** icons throughout the new tile.
- Borders ≥ 1.5dp `outlineVariant` (visible on E-Ink).
- No animations/shadows/gradients; toggle = immediate state change.
- Partial update instead of full reload: the toggle is a pure settings flow, no
  `Loading` pass; `SeriesDetailViewModel` override pattern stays untouched.
```
