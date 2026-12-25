# Design: Reset search + series-type filter while browsing

Date: 2026-06-07
Status: Draft for review

## Goal

Three small UI/UX extensions around the persistent search bar in the top bar:

1. **Clear button (✕) in the search field** — resets the search input **and** the results.
2. **Series-type filter while browsing** — a filter icon to the right outside the search bar
   (but in the top bar), only in the Browse/Library tab. Filters the series by type
   (Manga, Comic, Webtoon, Novel) without active text input. Active filters appear as
   removable chips **in** the search field. The filter selection is a non-modal
   context-menu overlay directly at the icon (multi-select).
3. **Meaningful placeholder** when a filter is active, the server is connected,
   but no series matches the filter — explains in detail how to set series types.
   Without a server, the existing "Connect server" placeholder remains.

## Context (current state)

- Search bar: `EinkSearchBar` (`app/ui/components/EinkSearchBar.kt`) — own `BasicTextField`,
  placeholder left, magnifier right. Enter/magnifier trigger `onSubmit`.
- Search state lives in `HomeScreen` (`query`, `submitted`); `submitted` goes to `LibraryScreen`.
  Tab switch resets `query`/`submitted`.
- Browse: `LibraryScreen` → `BrowseTab` renders a 3-column grid from `source.browse()`.
  The list is **flat** across all shelves; each `Series` only carries `contentTypeOverride`
  (the shelf default `defaultContentType` does not apply here). **Therefore: "unknown type"
  while browsing = `contentTypeOverride == null`.**
- `ContentType { MANGA, COMIC, NOVEL, WEBTOON }`; `Strings.localizedContentType(type)`
  returns localized labels incl. `typeUnknown`.
- Non-modal popups: `AnchoredMenuPopup` + `AnchorPositionProvider` exist **privately**
  in `SeriesDetailScreen.kt` (burger-type menu). Flat, hairline border, no Material dropdown.

## Design decisions (confirmed by the user)

- **Multi-select** of the series types (several active at once).
- **Always explanatory placeholder** as soon as a filter is active and the filtered result
  is empty (regardless of whether all series are unknown or typed ones exist that don't match).

## Components & changes

### A. `EinkSearchBar` — clear button + filter chips

New parameters:
- `chips: @Composable (RowScope.() -> Unit) = {}` — leading slot **before** the text field
  for the filter chips. Empty = nothing.
- `onClear: (() -> Unit)? = null` — if set **and** `query` is not empty: a ✕ icon button
  **left of the magnifier**. Click calls `onClear`.

Layout in the `decorationBox` row (from left):
`[chips…] [Box weight 1f: placeholder + inner] [✕ if query≠empty] [magnifier]`

The chips sit in a horizontally scrollable row (unproblematic with 1–2 types; prevents
layout breakage with several). Each chip: compact, hairline border (E-Ink), short type label
+ small ✕ for individual removal.

### B. Shared `AnchoredMenuPopup` (DRY refactor)

Extract `AnchoredMenuPopup` + `AnchorPositionProvider` from `SeriesDetailScreen.kt` to
`app/ui/components/AnchoredMenuPopup.kt` (unchanged behavior, now `internal`).
`SeriesDetailScreen` imports the shared version (private duplicate removed). The new
filter menu uses the same base → no popup duplication.

### C. Series-type filter menu

New composable (`app/ui/components/TypeFilterMenu.kt`): uses `AnchoredMenuPopup`,
shows the 4 `ContentType` options as a **multi-select toggle** (checkmark on active ones).
**No** "Auto" entry (that is an assignment, not a filter). Tapping toggles a type,
the menu stays open (multi-select); hardware back / outside click closes it.

### D. `HomeScreen` — state & wiring

- New state: `typeFilter: Set<ContentType>` (rememberSaveable via ordinals saver).
- Tab switch also resets `typeFilter` (like `query`/`submitted`).
- **Filter icon** (`Icons.Outlined.FilterList`) in the `CenterEnd` cluster, **only** `TAB_LIBRARY`,
  left of the existing sync icon. Position via `onGloballyPositioned` for the popup anchor.
- Click opens `TypeFilterMenu`. Selection mutates `typeFilter`.
- `EinkSearchBar` gets `onClear = { query=""; submitted="" }` and `chips = {}` with one
  chip per active type (label via `localizedContentType`), ✕ removes the type from `typeFilter`.
  Show chips only in the Browse tab.
- Pass `typeFilter` through to `LibraryScreen`.

### E. `LibraryScreen` / `BrowseTab` — filter logic & placeholder

New param `typeFilter: Set<ContentType>`.

**Pure filter function** (testable, extracted):
```
fun filterSeries(series: List<Series>, query: String, types: Set<ContentType>): List<Series> =
    series.filter { s ->
        (query.isBlank() || s.title.contains(query, ignoreCase = true)) &&
        (types.isEmpty() || s.contentTypeOverride in types)
    }
```

Empty-state logic in the `Content` branch when `shown` is empty:
- `typeFilter` **not** empty → detailed explanatory placeholder (`filterTypePlaceholder`).
- otherwise `query` not empty → existing `searchNoResults`.

`NoServer` stays unchanged (`libraryEmpty` = "Connect server"), even with an active filter.

### F. i18n (`Strings.kt`, DE + EN)

New keys:
- `clearSearch` — content description of the ✕ button ("Clear search" / "Clear search").
- `filterByType` — content description/label of the filter icon & menu title
  ("Filter by type" / "Filter by type").
- `filterTypePlaceholder` — the detailed explanatory text (multi-line, no doc needed), in essence:

  > No works found for the selected type.
  >
  > The app needs to know which reading mode each work uses (Manga, Comic, Webtoon, Novel).
  > Set the type either in bulk in the **Libraries** tab (edit library →
  > choose work type — applies to all works in it) or per series in the series details via the
  > **three-dot menu** top right → "Assign type".

  EN analogous.

## Tests

- **Unit (pure):** `filterSeries` — empty filter (all), single type, multi type,
  all-unknown→empty, typed-but-no-match→empty, title+type combined.
- **E2E:** Emulator `eink_test` against local test Komga: set filter → grid filters;
  filter to a type with no hits → explanatory placeholder; ✕ in the search field → reset; filter-chip ✕ → type removed.
  Screenshot as proof.

## Not in scope (YAGNI)

- Filter by status/genre/language.
- Filter in the settings or libraries tab.
- Persistence of the filter beyond app restart (only via `rememberSaveable`/tab lifetime).

## Invariants check

- Source-agnostic: the filter only uses the domain field `contentTypeOverride`, no Komga knowledge.
- E-Ink: flat popup, hairline chips, no animations, `AnchoredMenuPopup` instead of Material dropdown.
- No new cross-module import; everything in `app` + the pure filter function.
