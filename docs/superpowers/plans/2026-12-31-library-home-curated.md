# Plan: Curated "Library" home tab — user-selected series only, last-read first, custom sorting

Status: **In progress — T1 merged (#102)**
Branch: `rework/library-home` (off `main`); per-task PR branches `feat/library-home-<slug>`
Issue: https://github.com/lucasleonor/inkleaf/issues/19

Naming convention (user decision 2026-12-31): branches, commits and PR titles use semantic
conventional-commit prefixes (`feat(scope):`, `fix(scope):`, `chore:`, `docs(scope):`, `ci(scope):`,
`test(scope):`) — no `T<n>:` task-ID prefixes. The T1–T10 labels below are plan-internal task
IDs only.

## Goal (user's words)

Home/library shows only series the user explicitly selected ("add to library"), latest read on
top by default, with custom sorting (last read, title, author, recently added). The full source
browse stays as a separate tab. "Add to library" affordance on series detail. Selection state is
local per source and survives source disconnects.

## Confirmed decisions

| # | Decision | User's answer |
|---|----------|---------------|
| Q1 | Curated library = **new dedicated concept** (own Room table + repository), not reusing Collections | "New concept." |
| Q2 | Library becomes a **6th tab** and the **default tab**; Browse stays as a separate tab | "Let's add a 6th tab for now, it becomes the default tab" |
| Q3 | PRs target branch **`rework/library-home`** off `main` | "that branch name looks good, it should be off of main" |

## Current state (recon, branch `t3/71cdbfa8` @ 17111adc)

- **Tabs**: 5 destinations in `HomeScreen.kt:85-89` (`TAB_LIBRARY=0` … `TAB_SETTINGS=4`),
  mapped to `ShellDestinationId` enum in `ui/api/.../AppShellState.kt:9`
  (`LIBRARY, COLLECTIONS, GROUPS, PLUGINS, SETTINGS`). Adding a 6th means: new enum entry +
  new `ShellDestination` + new tab constant + reindexing.
- **DB**: `AppDatabase` v22. Pattern for per-source per-series storage:
  `series_overrides` table (`Entities.kt`, PK = `sourceId` + `seriesRemoteId`).
- **Settings**: `SettingsRepository` has `libraryGridZoom: Flow<Float>` +
  `setLibraryGridZoom` (Room key `library_grid_zoom` in `RoomSettingsRepository`).
  Same pattern for `librarySortOrder`.
- **SeriesDetailScreen**: header actions already have "Add to Collection" IconButton
  (`SeriesDetailScreen.kt:125-130`). "Add to Library" goes next to it.
- **i18n**: `Strings.kt` interface + DE/EN impls. Tab labels: `tabBrowse`, `collections`,
  `tabGroups`, `navPlugins`, `settingsTitle`.
- **ReadProgress**: `ReadProgressRepository` + `read_progress` table — needed for
  last-read sorting and progress display on library tiles.
- **StubSource**: holds title/id when source is gone — library entries survive disconnects
  because they store `(sourceId, seriesRemoteId, title)` locally.

## Design

### Data layer (domain + data)

1. **New domain model** `LibraryEntry` (`domain/model/LibraryEntry.kt`):
   ```kotlin
   data class LibraryEntry(
       val sourceId: Long,
       val seriesRemoteId: String,
       val title: String,          // cached for offline/StubSource display
       val addedAt: Long,           // epoch millis — for "recently added" sort
   )
   ```

2. **New domain enum** `LibrarySortOrder` (`domain/model/LibrarySortOrder.kt`):
   ```kotlin
   enum class LibrarySortOrder { LAST_READ, TITLE, AUTHOR, RECENTLY_ADDED }
   ```

3. **New repository interface** `LibraryRepository` (`domain/repository/LibraryRepository.kt`):
   ```kotlin
   interface LibraryRepository {
       fun entries(): Flow<List<LibraryEntry>>
       suspend fun isInLibrary(sourceId: Long, seriesRemoteId: String): Boolean
       suspend fun add(sourceId: Long, seriesRemoteId: String, title: String)
       suspend fun remove(sourceId: Long, seriesRemoteId: String)
       suspend fun removeSource(sourceId: Long)  // cleanup when server removed
   }
   ```

4. **Room**: new table `library_series` (v23 migration):
   ```kotlin
   @Entity(tableName = "library_series", primaryKeys = ["sourceId", "seriesRemoteId"])
   data class LibrarySeriesEntity(
       val sourceId: Long,
       val seriesRemoteId: String,
       val title: String,
       val addedAt: Long,
   )
   ```
   New DAO `LibraryDao`, registered in `AppDatabase`, `MIGRATION_22_23`.

5. **Room impl** `RoomLibraryRepository` in `data/repository/`.

6. **Settings**: add to `SettingsRepository`:
   ```kotlin
   val librarySortOrder: Flow<LibrarySortOrder>   // default LAST_READ
   suspend fun setLibrarySortOrder(order: LibrarySortOrder)
   ```
   Room key `library_sort_order` in `RoomSettingsRepository` (string enum name).

### App layer (UI + ViewModels)

7. **New ViewModel** `CuratedLibraryViewModel` (`app/ui/library/CuratedLibraryViewModel.kt`):
   - Injects `LibraryRepository`, `SettingsRepository`, `ActiveSource`, `ReadProgressRepository`.
   - `entries: StateFlow<List<LibrarySeriesUi>>` — joins library entries with source data
     (via `ActiveSource.get(sourceId)` → `seriesDetail` or cached title) and read progress
     for sorting + progress display.
   - `sortOrder: StateFlow<LibrarySortOrder>` + `setSortOrder(order)`.
   - Pure sorting logic extracted to a testable function `sortLibraryEntries(entries, progress, order)`.
   - Graceful fallback: if source is offline/unavailable, show cached title (StubSource pattern).

8. **New screen** `CuratedLibraryScreen` (`app/ui/library/CuratedLibraryScreen.kt`):
   - Reuses the existing library grid (`EInkLibraryGridCalculator`, `SeriesTile` via tiles slot).
   - Header: sort-order picker (dropdown/modal with 4 options) + grid zoom button (existing).
   - Empty state: "No series in your library yet. Browse and add series via the + button on series detail."
   - E-Ink design language: flat, 1.5px border, no animations, monochrome, Lucide icons.

9. **HomeScreen**: add 6th `ShellDestination` with `ShellDestinationId.LIBRARY_HOME` (or similar),
   make it index 0 (default). Shift existing tabs to 1-5. New tab constants.

10. **SeriesDetailScreen**: add "Add to Library" / "Remove from Library" toggle IconButton
    in header actions (next to existing "Add to Collection"). Uses `LibraryRepository`.

11. **i18n strings** (DE + EN): `tabLibrary` ("Library" / "Bibliothek"), `addToLibrary`,
    `removeFromLibrary`, `inLibrary`, `libraryEmpty`, `sortLastRead`, `sortTitle`,
    `sortAuthor`, `sortRecentlyAdded`, `librarySortBy`.

### Seam compliance

- No `KomgaSource` or source-specific types in ViewModels — `CuratedLibraryViewModel` uses
  `ActiveSource.get(sourceId)` → `BrowsableSource` only.
- Library entries store `(sourceId, seriesRemoteId, title)` locally — survives disconnects
  (StubSource pattern).
- All UI text via i18n.

## Task breakdown

| # | Task | Files touched | Tests |
|---|------|---------------|-------|
| T1 | Domain: `LibraryEntry`, `LibrarySortOrder`, `LibraryRepository` interface | `domain/` | Unit tests for model + sort logic |
| T2 | Data: `LibrarySeriesEntity`, `LibraryDao`, `MIGRATION_22_23`, `RoomLibraryRepository` | `data/` | DAO androidTest, repository test |
| T3 | Settings: `librarySortOrder` flow + setter in `SettingsRepository` + `RoomSettingsRepository` | `domain/`, `data/` | Settings repo test |
| T4 | App: `CuratedLibraryViewModel` + pure sort function + tests | `app/` | ViewModel unit test |
| T5 | App: `CuratedLibraryScreen` composable (grid + header + empty state) | `app/` | Compose preview/debug |
| T6 | App: HomeScreen 6th tab wiring (ShellDestinationId, tab constants, default tab) | `app/`, `ui/api/` | — |
| T7 | App: SeriesDetail "Add to Library" button + ViewModel wiring | `app/` | — |
| T8 | i18n: all new strings DE + EN | `app/i18n/Strings.kt` | Compile-time parity check |
| T9 | DI: Hilt providers for `LibraryRepository` | `app/` | — |
| T10 | E2E: verify add/remove from series detail, library tab shows entries, sort works, offline survival | `app/androidTest/` | Instrumented test |

## Non-goals (follow-up issues)

- Sync curated library across devices via Komga collection mirror (separate issue, noted in #19).
- Sections within the library tab (e.g. "currently reading" vs "all library").
- Grid options specific to library tab beyond existing zoom.
- **Auto-download on read** (later, configurable setting): when a series is in the library AND the user opens/reads a book, auto-enqueue download. Gate = `isInLibrary && reading`. Settings toggle.
- **Auto-add to library on engagement** (later, configurable setting): if the user reads >X% of a book or spends >X minutes in it and the series is NOT in the library, auto-add it. Configurable thresholds (percent and/or minutes) in Settings.
- **Move Plugins tab into Settings** (separate issue): drop `ShellDestinationId.PLUGINS` from the home tabs, surface plugin management under Settings → Plugins.
