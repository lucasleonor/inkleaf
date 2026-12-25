# D1: Detail routes modular — `detail` region slot — Design-Spec

**State:** 2026-06-12 · **Status:** Design (not built yet) · **Sub-project D1** of the
Roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`

> **Self-contained:** A fresh session without conversation context can implement this. Before building, read:
> `komga-plugins` skill (capability recipe, pillar 3), `architecture-seams.md` (UI slot seam),
> `shared-structure-before-variants.md` (D1 extracts a shared scaffold — exactly this rule).
> **Direct model:** the six built region slots in
> `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt` (most recently `overlay`, `git show 7f0b654`).
> D1 is the same slot pattern for a **seventh** region — this time the full-screen detail **scaffold**.

## 1. Goal

Put the **shared full-screen detail scaffold** of the detail routes (`Scaffold` + header via the `header` slot +
optional snackbar + scrolling body) behind a named, addressable **`detail` region**. Today **every** detail route
builds this scaffold itself (duplicate); D1 centralizes it **and** makes it exchangeable. Thus not only the header
(already a slot), but the **detail page arrangement** becomes pack-swappable — the first step toward the later
`DetailShell` (roadmap: "region-composed, extendable to DetailShell").

## 2. Scope (user decision 2026-06-12): two routes cleanly, CollectionDetail later

- **In D1:** `SeriesDetailScreen` + `GroupBrowseRoute`. Both already use the `header` slot with the
  standard signature `(title, onBack, actions)` → clean, low-risk cut.
- **NOT in D1 → follow-up task D1.1:** `CollectionDetailScreen`. It breaks the pattern (own `TopAppBar`
  **with search field in the header** instead of the `header` slot; own `MemberTile` instead of the `tiles` slot). Its
  search-in-header is a separate UX decision and is handled separately. **D1 does not touch CollectionDetail.**

## 3. The cut — the scaffold, not the body content

**`detail` slot-ifies the scaffold frame, not the body content.**

- **Pack-chosen (exchangeable):** *how* the detail page is framed — scaffold structure, where the header
  sits, how snackbar/body are arranged. (A tablet pack could later build master-detail.)
- **Host-/route-built (stays):** the concrete body (hero card, chapter/series grid, viewMode toggle,
  dialogs, ViewModel/state, navigation). These genuinely differ per route and stay in the respective
  screen. The body goes into the surface as a **host-built** `@Composable (PaddingValues) -> Unit` (the pack
  places it, never rebuilds it — "UI new, core logic same").

> **Hero/grid arrangement stays in the body (deliberate, YAGNI):** hero as a standalone surface piece + grid
> ownership would be the `DetailShell` expansion stage. D1 first makes the shared *scaffold* modular — that is the
> really duplicated part. SeriesDetail's hero stays a full-span grid item *in* the body.

## 4. Starting point (current, verified)

- **`app/.../ui/series/SeriesDetailScreen.kt`** (`fun SeriesDetailScreen(onBack, onOpenBook, viewModel,
  collectionsVm)`, line 89): builds
  ```kotlin
  Scaffold(
      topBar = { LocalResolvedSlots.current.header(title, onBack) { /* Bookmark + Home */ } },
      snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding -> when (state) { Loading/NoServer/Error/Content -> … SeriesDetailContent(…, Modifier.fillMaxSize().padding(padding)) } }
  ```
  Plus `TypeMenu`/`AddToCollectionSheet` overlays **after** the Scaffold (stay in the screen). `title`
  depends on the state.
- **`app/.../ui/groups/GroupBrowseRoute.kt`** (`fun GroupBrowseRoute(shelfId, onBack, onOpenSeries,
  viewModel)`, line 32): builds
  ```kotlin
  Scaffold(topBar = { LocalResolvedSlots.current.header(title, onBack) { IconButton(Refresh) } }) { padding ->
      when (state) { Loading/NoServer/Error/Content -> LazyVerticalGrid(Fixed(3), …padding…) { items { SeriesTile(...) } } }
  }
  ```
  No snackbar.
- **`UiSlots.kt`** — carries header+homeHeader+dialog+settings+tiles+overlay; already imports from several
  ui packages → import from `ui.series`/a new location is regular. Pattern: `UiSlotPack`/`ResolvedSlots`/
  `DefaultSlots`/pure `UiSlots.resolve`/`LocalResolvedSlots`.
- **`SlotFallbackTest.kt`** — pure resolver tests (`assertSame`), 2 per region, **real umlauts** in the test names.

## 5. Design

### 5.1 capability surface `DetailScaffoldState`

New file `app/src/main/kotlin/com/komgareader/app/ui/detail/DetailScaffold.kt` (new package `ui.detail`).

```kotlin
/** Capability surface of the full-screen detail scaffold: title + back + header actions (→ header slot),
 *  optional snackbar host, and the host-built body. A [DetailSlot] pack frames these pieces; the
 *  body (hero/grid/dialogs/state) is built by the host, the pack only places it. E-Ink invariants + the
 *  header look are enforced via header slot/host, not part of this. */
data class DetailScaffoldState(
    val title: String,
    val onBack: () -> Unit,
    val actions: @Composable RowScope.() -> Unit = {},
    val snackbarHost: @Composable () -> Unit = {},
    val content: @Composable (padding: PaddingValues) -> Unit,
)
```

### 5.2 `DefaultDetailScaffold` — the verbatim extracted renderer

```kotlin
@Composable
fun DefaultDetailScaffold(state: DetailScaffoldState) {
    Scaffold(
        topBar = { LocalResolvedSlots.current.header(state.title, state.onBack, state.actions) },
        snackbarHost = state.snackbarHost,
    ) { padding -> state.content(padding) }
}
```
That is exactly the scaffold duplicated in both routes today (Scaffold + header slot + snackbar + padding-
passed-through body). **Behavior-identical.**

> **Check the `header` signature:** the `header` slot is `(title, onBack, actions: @Composable RowScope.() ->
> Unit)`. `DefaultDetailScaffold` passes `state.actions` as the third argument. (In today's
> routes the actions lambda is a trailing lambda — semantically identical.)

### 5.3 Slot contract in `UiSlots.kt` (additive)

```kotlin
typealias DetailSlot = @Composable (state: DetailScaffoldState) -> Unit
```
- `UiSlotPack(header, homeHeader, dialog, settings, tiles, overlay, detail: DetailSlot? = null)`
- `ResolvedSlots(…, detail: DetailSlot)`
- `UiSlots.resolve`: `detail = pack.detail ?: DefaultSlots.detail`
- `DefaultSlots.detail: DetailSlot = { state -> DefaultDetailScaffold(state) }` (imports `DetailScaffoldState`,
  `DefaultDetailScaffold` from `ui.detail`)
- Class KDoc at the top: add `detail` as the seventh region (the first six are chrome regions; `detail`
  is the full-screen detail scaffold — briefly classify that it composes via the `header` slot).

### 5.4 Migrate the routes

**SeriesDetailScreen:** replace the `Scaffold(topBar=…header…, snackbarHost=…){ padding -> when(state){…} }`
with:
```kotlin
val title = (state as? SeriesDetailUiState.Content)?.seriesTitle ?: "Series"
LocalResolvedSlots.current.detail(
    DetailScaffoldState(
        title = title,
        onBack = onBack,
        actions = { /* Bookmark IconButton (as today) + Home IconButton (LocalOnHome) */ },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        content = { padding -> when (val current = state) { Loading/NoServer/Error/Content -> … } },
    ),
)
```
The `TypeMenu`/`AddToCollectionSheet` overlays stay **unchanged after** the `detail` call. The
actions logic (inAnyCollection computation etc.) moves 1:1 into the `actions` lambda.

**GroupBrowseRoute:** analogous — `actions = { IconButton(onClick={viewModel.refresh()}){Icon(Refresh)} }`,
`content = { padding -> when(state){ … LazyVerticalGrid(...) } }`, no `snackbarHost`.

> **`title` strings:** For SeriesDetail `"Series"` is used, for Group the shelf name — **adopt
> exactly the current values** (no new i18n key, no behavior change).

### 5.5 E-Ink invariants (host-enforced)

`detail` renders only structure; header look/motion stay with the `header` slot resp. `LocalEinkMode`/
`LocalDesignTokens` — host-enforced. No animation in the scaffold.

## 6. Swap proof (debug preview, no user setting)

`app/src/debug/kotlin/com/komgareader/app/ui/detail/DetailSlotPreview.kt`: an `AlternativeDetailScaffold`
(`DetailSlot`) with a **different framing** — e.g. body **without** Material Scaffold, own slim
title bar instead of the header slot, or snackbar omitted — plus `@Preview` with
`LocalResolvedSlots provides UiSlots.resolve(UiSlotPack(detail = AlternativeDetailScaffold))` via a
`DefaultDetailScaffold` call with a fake `DetailScaffoldState`. Document omitted capabilities in the KDoc
(R1–R4 lesson). Template: `app/src/debug/.../ui/reader/OverlaySlotPreview.kt`.

## 7. Tests

- **Pure (extend `SlotFallbackTest.kt`):** two tests analogous to overlay — a missing `detail` slot falls back to
  `DefaultSlots.detail` (`assertSame`); a supplied one overrides. **Real umlauts** in the test names (`if`/`back`/
  `overrides`). Update the KDoc header (seven regions).
- **E2E (emulator `eink_test`, 1264×1680, test Komga connected):**
  - Library → open series: SeriesDetail appears **unchanged** (header with title/bookmark/home,
    hero card, chapter grid, Read/Download). Bookmark + Home work.
  - Open a group (Libraries tab/groups): GroupBrowse shows **unchanged** header (title +
    refresh) + 3-column series grid. Refresh works.

## 8. Acceptance

- `DetailScaffoldState` + `DefaultDetailScaffold` in `ui.detail`; `detail` region additive in
  `UiSlots.kt` (six existing regions untouched).
- `SeriesDetailScreen` + `GroupBrowseRoute` no longer build the scaffold **themselves**, but via
  `LocalResolvedSlots.current.detail(...)`; body/hero/grid/overlays/state unchanged. Signatures of
  both screens unchanged.
- `DefaultDetailScaffold` behavior-/pixel-identical (shown via E2E). Pure fallback tests green. Swap preview
  compiles. **CollectionDetailScreen untouched.**
- `architecture-seams.md` (UI slot seam: seventh region `detail`) + `big-picture-and-goals.md` roadmap
  (D1 partially done, D1.1 = CollectionDetail open) + memory roadmap updated in the same commit.

## 9. Not in D1 (YAGNI)

CollectionDetail (→ D1.1). No `DetailShell` pack. No hero-as-standalone-surface piece, no grid
ownership in the scaffold (→ later DetailShell stage). No user override, no `ui-api` module. No
change to `SeriesDetailContent`/hero/`ChapterTile`/`SeriesTile`/ViewModels.

## References

Roadmap `2026-06-12-complete-ui-modularity-roadmap.md` · `architecture-seams.md` (UI slot seam) ·
`shared-structure-before-variants.md` · `komga-plugins` skill · model builds R1–R4 (most recently `overlay`,
7f0b654). Follow-up task: **D1.1** (CollectionDetail: search header + MemberTile into the seam). Later expansion stage:
**DetailShell** (hero/grid as arrangeable pieces, master-detail on tablet).
