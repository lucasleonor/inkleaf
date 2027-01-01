# Plan: remove old "Libraries" tab + in-library badge on Browse (2026-12-31)

Two small changes on top of `rework/library-home` (issue #19 follow-ups), each its own PR:

## PR 1 — `feat/home-remove-old-libraries`: remove the old "Libraries" (shelves/groups) tab

The drawer/bottom-nav item labeled **Libraries** is `ShellDestinationId.GROUPS` →
`GroupsScreen` (Komga shelves list) → `GroupBrowseRoute`. The curated **Library** tab
(`LIBRARY_HOME`) and **Browse** (`LIBRARY`) stay untouched.

Removal scope (complete removal, no dead code):

1. Delete `app/ui/groups/` (`GroupsScreen`, `GroupsViewModel`, `GroupBrowseRoute`,
   `GroupBrowseViewModel`) and their tests `app/src/test/.../ui/groups/`.
2. `ui-api/.../AppShellState.kt`: drop `GROUPS` from `ShellDestinationId`.
3. `HomeScreen.kt`: drop the GROUPS destination, `groupsHeader`, `groupsVm`,
   `groupsViewMode`, `showCreateGroup`, the `onOpenGroup` parameter; reindex
   `TAB_*` constants (PLUGINS=3, SETTINGS=4).
4. `MainActivity.kt`: drop the `onOpenGroup` argument, the `group/{shelfId}` route and
   the now-unreachable `series_vm/{seriesId}/{shelfId}/{sourceId}` route
   (only GroupBrowse navigated there), plus the `GroupBrowseRoute` import.
5. Debug previews referencing GROUPS/`AppIcons.Groups` (`DeclarativeShellPreview`,
   `FloatingNavShellPreview`): swap to another destination/icon so they still compile.
6. Icons: remove `IconKey.Groups`, its `DefaultIconPack` mapping and `AppIcons.Groups`
   (no remaining users).
7. Settings: remove `librariesViewMode`/`setLibrariesViewMode` (`SettingsRepository`,
   `RoomSettingsRepository` incl. `KEY_LIBRARIES_VIEW_MODE`) — only the groups tab used it;
   update the test fakes that implement the interface.
8. i18n: remove the 9 keys used only by the groups UI — `tabGroups`, `newGroup`,
   `groupName`, `deleteGroup`, `noGroupsHint`, `noServerHint`, `createLibrary`,
   `selectLibraries`, `fallbackType` — from `Strings` (interface + DE + EN) and
   `MapBackedStrings`.

Kept deliberately: `ShelfRepository` (still used by `LibraryViewModel`,
`SeriesDetailViewModel`, `ReaderViewModel`), the `series/{seriesId}/{sourceId}` route,
`ShellDestinationId.LIBRARY_HOME`/`LIBRARY`.

## PR 2 — `feat/library-browse-in-library-badge`: badge on Browse tiles

On the Browse tab (`LibraryScreen`) each series tile shows a small library glyph
(top-start corner, opposite the existing local/cloud badge at top-end) when
`(sourceId, remoteId)` is in `LibraryRepository`.

1. `ui-api/.../slots/TileState.kt`: add `inLibrary: Boolean = false` (default keeps
   existing constructions compiling).
2. `app/.../components/SeriesTile.kt`: `SeriesTile(...)` gains `inLibrary: Boolean = false`,
   passed into `TileState`; `TileCoverContent` renders the badge (shared by
   `DefaultSeriesTile` and `AuroraSeriesTile`) with `AppIcons.Library`.
3. `LibraryGridRenderer` (+ `EinkPagedGridRenderer`, `SmartphoneScrollGridRenderer`):
   thread `librarySeriesKeys: Set<Pair<Long, String>> = emptySet()` through `Render`/`DrawPage`
   into `SeriesTile(inLibrary = ...)`. `CuratedLibraryScreen` keeps the default (every tile
   there is in the library by definition — a badge would be noise).
4. `LibraryViewModel`: inject `LibraryRepository`, expose
   `libraryKeys: StateFlow<Set<Pair<Long, String>>>` derived from `entries()`.
5. `LibraryScreen`: collect `libraryKeys`, pass through `BrowseTab` into the renderer.

No new i18n key (badges are icon-only, like the existing local/cloud badge with
`contentDescription = null`).

## Verification

`./gradlew :domain:test :data:compileDebugKotlin :app:testDebugUnitTest :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :ui:api:compileDebugKotlin`
plus `:app:assembleDebug`. Emulator check of drawer/bottom-nav item count and a Browse
tile badge.
