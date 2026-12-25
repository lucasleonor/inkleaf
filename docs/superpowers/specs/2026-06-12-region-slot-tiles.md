# Region-Slot R3: `tiles` (SeriesTile) — Design-Spec

**State:** 2026-06-12 · **Status:** Design (not built yet) · **Sub-project R3** of the
Roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`

> **Self-contained:** A fresh session without conversation context can implement this. Before building, read:
> `komga-plugins` skill (capability recipe, pillar 3), `architecture-seams.md` (UI slot seam) and
> `shared-structure-before-variants.md` (the consolidation in §3 is owed to exactly this rule).
> **Direct model:** the already built regions **dialog** (R1, `git show ad8f0cc`) + **settings**
> (R2) in `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt`. R3 is the same pattern for the
> fifth region — with an **up-front DRY step**.

## 1. Goal

Put the **library tile** (`SeriesTile` — cover + local/cloud badge + title band) behind a named,
addressable **`tiles` region**. A UI pack can render the tile differently (different badge,
different title style, different frame) without the grid callers changing. Fifth region after
**header · homeHeader · dialog · settings**.

## 2. The cut — the single tile, not the grid

**The slot swaps the single series tile, not the grid.** Consistent with the predecessor regions
(dialog = one dialog, header = one header): the `tiles` region is **one `SeriesTile`**. The
`LazyVerticalGrid` + the column count stay **screen-owned** (each screen owns its grid/layout —
analogously: the dialog caller decides *when* a dialog appears, the slot only *what* it looks like).

- **Host-built/screen-owned (stays):** the grid, the column count (`GridCells.Fixed(3)` etc.), which
  `Series` are shown, the navigation (`onClick`/`onLongClick` with `sourceId`).
- **Pack-chosen (exchangeable):** *how* a single tile looks (cover frame, badge, title band).

> **Why not the whole grid:** column count/padding/which items are screen-specific (Library fixed 3,
> SeriesDetail adaptive, Collections switchable). A "grid slot" would have to force all of that into one surface.
> Book tiles (`ChapterTile`), collage tiles (`CollageTile`) and member tiles are **separate** later
> regions — R3 covers the **series tile** (which occurs in Library + groups).

## 3. Up-front step (MANDATORY, before the slot): unify `GroupSeriesCover` → `SeriesTile`

`shared-structure-before-variants.md`: before the series tile goes behind a slot, the existing
**near-duplicate is eliminated** — otherwise a tiles pack reskins only the library, not the groups.

**Current:** `GroupBrowseRoute.kt` (lines 117-170) has a private `GroupSeriesCover`, a ~95% clone of
`SeriesTile`. Three deviations, all approved by the user for unification (2026-06-12):
1. **no `.clip(RoundedCornerShape(4.dp))`** → cover square behind rounded frame (SeriesTile clips).
2. **title as inline `Text` with `fontSize = 10.sp`, padding 2** instead of the shared `TileTitleBand`
   (`labelSmall`, padding 6/3).
3. **no `onLongClick`** (only `onClick`).

**Target:** `GroupBrowseRoute` calls the central `SeriesTile` (after the slot refactor, automatically via the
slot). The cosmetic diffs (rounded corners, `TileTitleBand`) are **intended** (consistent look).
**Long-press:** `GroupBrowseRoute` has **no** download callback (only `onOpenSeries` + its own
`GroupBrowseViewModel`); therefore pass `onLongClick = {}` — **behavior-identical** (GroupSeriesCover had
no long-press anyway), no VM plumbing, no scope growth.

**Concretely:** delete `GroupSeriesCover`; the `items {}` loop (lines 102-108) calls
```kotlin
SeriesTile(
    series = series,
    isLocal = series.remoteId in localSeriesIds,
    onClick = { onOpenSeries(series.remoteId, series.sourceId) },
    onLongClick = {},
)
```
Add `import com.komgareader.app.ui.components.SeriesTile`; then remove now-unused imports in
`GroupBrowseRoute.kt` (the ones only `GroupSeriesCover` needed: `ImageRequest`, `SourceCover`,
`FilteredAsyncImage`, `CircleShape`, `AppIcons`, `ContentScale`, `TextOverflow`, `Color`, `remember`,
`LocalContext`, `combinedClickable`, `aspectRatio`, `border`, `background`, `size`, `Icon` etc. — **check per
compiler/`grep`** which are still used elsewhere in the file, delete only the truly dead ones).

## 4. Starting point (current, verified)

- **`app/.../ui/components/SeriesTile.kt`** — `SeriesTile(series, isLocal, onClick, onLongClick, modifier)`
  (lines 44-91). Body: `Box(aspectRatio 2/3, clip+border 1.5dp, combinedClickable) { FilteredAsyncImage(cover
  via SourceCover) · local/cloud badge(TopEnd) · TileTitleBand(BottomStart) }`. Cover request via
  `ImageRequest…SourceCover(sourceId, remoteId, isSeries=true).crossfade(false)`. The shared
  `TileTitleBand` (lines 99-116) + `TileScrim` stay in the file. **One** call site so far
  (`LibraryScreen.kt:162`), after §3 a second (`GroupBrowseRoute`).
- **`UiSlots.kt`** — carries header+homeHeader+dialog+settings (UiSlotPack/ResolvedSlots/DefaultSlots/
  resolve/LocalResolvedSlots).
- **`SlotFallbackTest.kt`** — pure resolver tests (`assertSame`), 2 per region, **real umlauts** in the test names.

## 5. Design

### 5.1 capability surface `TileState` (in `SeriesTile.kt`)

```kotlin
/** Capability surface of the tile region: the series + its local status + the navigation callbacks.
 *  A [TilesSlot] pack renders a tile from it; cover loading/E-Ink filter are host-enforced
 *  (FilteredAsyncImage), not part of this. */
data class TileState(
    val series: Series,
    val isLocal: Boolean,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit,
)
```

### 5.2 `DefaultSeriesTile(state: TileState, modifier: Modifier = Modifier)` (in `SeriesTile.kt`)

The Onyx renderer **verbatim** extracted from today's `SeriesTile` body (reads `state.series`/
`state.isLocal`/`state.onClick`/`state.onLongClick`). Continues to use `TileTitleBand`/`FilteredAsyncImage`.
The `modifier` stays a parameter (grid-item layout) — unlike dialog, because a tile in the grid
can carry a layout modifier; per `grep` the library call site has no explicit `modifier`, but
the default renderer keeps it for future callers.

### 5.3 `SeriesTile` becomes a thin host wrapper (signature unchanged)

```kotlin
@Composable
fun SeriesTile(series: Series, isLocal: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    LocalResolvedSlots.current.tiles(TileState(series, isLocal, onClick, onLongClick), modifier)
}
```

> **Modifier-in-slot decision:** The slot contract carries the `modifier` as a second parameter (see below),
> because a grid tile needs a layout modifier — unlike dialog/settings (full-surface). This keeps
> the only existing call site (`LibraryScreen`) and the new one (`GroupBrowseRoute`) unchanged.

### 5.4 Slot contract in `UiSlots.kt` (additive)

```kotlin
typealias TilesSlot = @Composable (state: TileState, modifier: Modifier) -> Unit
```
- `UiSlotPack(header, homeHeader, dialog, settings, tiles: TilesSlot? = null)`
- `ResolvedSlots(header, homeHeader, dialog, settings, tiles: TilesSlot)`
- `UiSlots.resolve`: `tiles = pack.tiles ?: DefaultSlots.tiles`
- `DefaultSlots.tiles: TilesSlot = { state, modifier -> DefaultSeriesTile(state, modifier) }`
  (import `TileState`, `DefaultSeriesTile`)
- Update the class KDoc at the top to "header + homeHeader + dialog + settings + tiles built"; target regions
  (overlay/nav) untouched.

### 5.5 E-Ink invariants (host-enforced)

Cover loading via `FilteredAsyncImage` (E-Ink desaturation) + `crossfade(false)` stays in the
`DefaultSeriesTile` — host-enforced, not a pack matter. The slot only supplies the tile structure.

### 5.6 Swap proof (debug preview, no user setting)

`app/src/debug/kotlin/com/komgareader/app/ui/components/TileSlotPreview.kt`: an `AlternativeTile`
(`TilesSlot`) with a **different arrangement** — e.g. title **above** the cover instead of a scrim band below, or
badge bottom-left — plus `@Preview` with `LocalResolvedSlots provides
UiSlots.resolve(UiSlotPack(tiles = AlternativeTile))` via a `SeriesTile` call with a fake `Series`.
Analogous to `DialogSlotPreview.kt`/`SettingsSlotPreview.kt`. If `AlternativeTile` deliberately omits a surface capability,
document that in the KDoc (R1/R2 lesson).

## 6. Tests

- **Pure (extend `SlotFallbackTest.kt`):** two tests analogous to settings — a missing `tiles` slot falls back to
  `DefaultSlots.tiles` (`assertSame`); a supplied one overrides. **Real umlauts** in the test names (`if`/`back`/
  `overrides`). Update the KDoc header.
- **E2E (emulator `eink_test`, 1264×1680):** the library (Browse) shows the 3-column tile grid
  **unchanged** (cover, local/cloud badge, title band); group browse now shows the **same** tile
  with rounded cover frame + `TileTitleBand` (cosmetically consolidated). Tapping a tile opens the series.
  (Test Komga must be connected — otherwise if necessary library-empty/connect screen + compile/unit as proof.)

## 7. Acceptance

- `GroupSeriesCover` removed; `GroupBrowseRoute` uses `SeriesTile` (`onLongClick = {}`); dead imports gone.
- `SeriesTile` renders via `LocalResolvedSlots.current.tiles(...)`; `LibraryScreen.kt:162` unchanged.
- `UiSlotPack`/`ResolvedSlots`/`DefaultSlots`/`UiSlots.resolve` carry `tiles` additively; the four
  existing regions untouched.
- `DefaultSeriesTile` behavior-/pixel-identical to the old `SeriesTile` (library E2E). Pure fallback tests
  green. Swap preview compiles.
- `architecture-seams.md` (UI slot seam: "five regions built") + `big-picture-and-goals.md` roadmap +
  memory roadmap updated in the same commit (docs-match-code).

## 8. Not in R3 (YAGNI)

No user tiles override, no `ui-api` module, no touch of overlay/nav slots. **No** slot-ification
of the other tile types (`ChapterTile`/book, `CollageTile`/collection, `MemberTile`, `AddWorkTile`) — those
are separate later regions/tasks; R3 = only the **series tile**. No change to the grid/column count of the screens.

## References

Roadmap `2026-06-12-complete-ui-modularity-roadmap.md` · `architecture-seams.md` (UI slot seam) ·
`shared-structure-before-variants.md` (consolidation §3) · `komga-plugins` skill (capability recipe) ·
model builds R1 `dialog` (ad8f0cc) + R2 `settings`.
