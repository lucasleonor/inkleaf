# D1.1: CollectionDetail into the `detail` seam + header search capability — Design spec

**As of:** 2026-06-12 · **Status:** Design (not yet built) · **Sub-project D1.1** (follow-up of D1) of the
roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`

> **Self-contained:** a fresh session without conversation context can implement this. Before building, read:
> `komga-plugins` skill (capability recipe), `architecture-seams.md` (UI slot seam), the **D1 spec**
> `2026-06-12-detail-routes-modular-D1.md` (the `detail` slot, commit 086f612) and `HomeHeader.kt`
> (`HomeHeaderSearch` as the model for the search capability). Direct model for the slot pattern: the
> seven built regions in `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt`.

## 1. Goal & user decisions (2026-06-12)

`CollectionDetailScreen` is the last detail route breaking the pattern: its own `TopAppBar` (instead of the
`header` slot) with **title↔search-field switching** (magnifier toggle) + actions (add/sync/delete), and its own
`MemberTile`. D1.1 brings it into the `detail` seam.

**User decision:** the `header` region is extended into a **capability surface `HeaderState` with an optional
search capability** — **backward compatible**: the existing 4 productive call sites of
`current.header(title, onBack) { actions }` stay **unchanged** via a **thin compat path (extension)**.
CollectionDetail then uses the search capability (title↔search field as today) **via** the
`header` slot, embedded in the `detail` slot.

## 2. Scope

- **In D1.1:** (a) `header` region → `HeaderState` surface with optional `HeaderSearch` (backward compatible);
  (b) the `detail` scaffold can pass search through; (c) `CollectionDetailScreen` onto `detail`+`header` slot.
- **NOT in D1.1:** `MemberTile` stays its own tile (collection member = series **or** book, with
  remove button — not a `SeriesTile`). A `member`-tiles region is a later, own sub-project.
  No `DetailShell`, no user override, no `ui-api` module.

## 3. Starting point (current, verified)

- **`UiSlots.kt`** — `HeaderSlot = @Composable (title: String, onBack: (()->Unit)?, actions: @Composable
  RowScope.() -> Unit) -> Unit` (3-arg). `DefaultSlots.header` calls `StandardTopAppBar(title, onBack,
  actions)`. `ResolvedSlots(val header: HeaderSlot, …)`. Pack field `UiSlotPack(val header: HeaderSlot? =
  null, …)`. `UiSlots.resolve`: `header = pack.header ?: DefaultSlots.header`.
- **4 productive call sites** of `current.header(...)` (all 3-arg form, **must stay unchanged**):
  `EinkComponents.kt:381` (SubPageScaffold), `SettingsRoute.kt:36`, `DetailScaffold.kt:32`
  (the `detail` scaffold), `HeaderSlotPreview.kt:51` (debug). Plus the D1 `DefaultDetailScaffold`.
- **`StandardTopAppBar`** (`app/.../ui/components/StandardTopAppBar.kt:23`): `(title: String, onBack:
  (()->Unit)? = null, actions: @Composable RowScope.() -> Unit = {})` → `TopAppBar{ Text(title);
  navIcon=Back; actions }`.
- **`CollectionDetailScreen.kt`** (`fun CollectionDetailScreen(collectionId, onBack, onOpenSeries,
  viewModel, libraryVm)`, line 80): `Column { CollectionDetailHeader(...); LazyVerticalGrid(Fixed(3)){ items
  { MemberTile(...) } } }`. `CollectionDetailHeader` (private, line 215) is a `TopAppBar` that shows a search field
  instead of the title when `searchActive` (`onOpenSearch`/`onCloseSearch`/`query`/`onQueryChange`),
  back on the left, actions on the right (Add only when `isSeries`, Sync with anchor, Delete). Popups `showSyncPanel`/
  `showAdd`/`showDelete` + `collection==null` early return stay.
- **`DetailScaffoldState`** (`app/.../ui/detail/DetailScaffold.kt`, from D1): `(title, onBack, actions={},
  snackbarHost={}, content)`. `DefaultDetailScaffold` calls `current.header(state.title, state.onBack,
  state.actions)`.
- **`HomeHeaderSearch`** (`HomeHeader.kt:38`) — model surface (query/onQueryChange/onSubmit/placeholder/…).
- **`SlotFallbackTest.kt`** — pure resolver tests, 2 per region; header tests check `resolved.header`.

## 4. Design

### 4.1 Search capability + header surface (in `UiSlots.kt`)

```kotlin
/** Optional search capability of a header: magnifier toggle (onOpen/onClose) + search field state. `active`
 *  → header shows the search field instead of the title; otherwise a magnifier in front of [HeaderState.actions]. */
data class HeaderSearch(
    val active: Boolean,
    val query: String,
    val onQueryChange: (String) -> Unit,
    val onOpen: () -> Unit,
    val onClose: () -> Unit,
    val placeholder: String? = null,
)

/** Capability surface of the header region: title + optional back + actions + optional search. A
 *  pack renders the top bar from this. Look/E-Ink stays host-enforced. */
data class HeaderState(
    val title: String,
    val onBack: (() -> Unit)?,
    val actions: @Composable RowScope.() -> Unit = {},
    val search: HeaderSearch? = null,
)
```

### 4.2 Slot signature becomes HeaderState-based — backward compatible

```kotlin
typealias HeaderSlot = @Composable (state: HeaderState) -> Unit
```
- `UiSlotPack(val header: HeaderSlot? = null, …)` — **pack field name stays `header`** (a pack supplies
  a HeaderState renderer).
- `ResolvedSlots(val headerSlot: HeaderSlot, …)` — the resolved renderer property is called **`headerSlot`**
  (not `header`), so the **compat extension** `header(title, onBack, actions)` applies without
  property collision. The other six fields (homeHeader/dialog/settings/tiles/overlay/detail)
  unchanged.
- `UiSlots.resolve`: `headerSlot = pack.header ?: DefaultSlots.header`.
- `DefaultSlots.header: HeaderSlot = { state -> DefaultHeader(state) }`.

### 4.3 Thin compat path (extension) — keeps the 4 call sites verbatim

```kotlin
/** Compat form for headers without search: builds the [HeaderState] surface and calls the slot. Keeps the
 *  existing `current.header(title, onBack){ actions }` calls unchanged. */
@Composable
fun ResolvedSlots.header(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
) = headerSlot(HeaderState(title, onBack, actions))
```
Thus `current.header("…", onBack) {}` and `current.header(t, b, a)` resolve to this extension —
**no text change** at the 4 call sites + preview. The search-capable path calls `current.headerSlot(
HeaderState(…, search = …))` directly (or via the `detail` scaffold, §4.5).

### 4.4 `DefaultHeader` — search-capable Onyx renderer (in `UiSlots.kt` or `StandardTopAppBar.kt`)

```kotlin
@Composable
fun DefaultHeader(state: HeaderState) {
    val search = state.search
    if (search != null && search.active) {
        // TopAppBar: back on the left, search field (TextField, autofocus, onQueryChange) instead of the title,
        // close action (search.onClose) — analogous to today's CollectionDetailHeader search mode.
    } else {
        StandardTopAppBar(
            title = state.title,
            onBack = state.onBack,
            actions = {
                if (search != null) IconButton(onClick = search.onOpen) { Icon(AppIcons.Search, …) }
                state.actions()
            },
        )
    }
}
```
> **Verbatim** take over the search-field block from today's `CollectionDetailHeader` (line ~237 ff.,
> `searchActive` branch: `FocusRequester`, "closes only on renewed focus loss") — same
> behavior, only now central in `DefaultHeader`. No new i18n key (reuse existing search strings).

### 4.5 The `detail` scaffold passes search through

`DetailScaffoldState` gets an optional `search` field:
```kotlin
data class DetailScaffoldState(
    val title: String,
    val onBack: () -> Unit,
    val actions: @Composable RowScope.() -> Unit = {},
    val search: HeaderSearch? = null,            // NEW
    val snackbarHost: @Composable () -> Unit = {},
    val content: @Composable (padding: PaddingValues) -> Unit,
)
```
`DefaultDetailScaffold`: `topBar = { LocalResolvedSlots.current.headerSlot(HeaderState(state.title,
state.onBack, state.actions, state.search)) }` (instead of the 3-arg compat form — so `search` flows through).
SeriesDetail/GroupBrowse leave `search = null` (behavior unchanged).

### 4.6 `CollectionDetailScreen` onto `detail`+`header`

Replace the `Column { CollectionDetailHeader(...); LazyVerticalGrid(...) }` with:
```kotlin
LocalResolvedSlots.current.detail(
    DetailScaffoldState(
        title = collection.name,
        onBack = onBack,
        actions = { /* Add (only isSeries) · Sync (with anchor) · Delete — 1:1 from CollectionDetailHeader */ },
        search = HeaderSearch(
            active = searchActive, query = query, onQueryChange = { query = it },
            onOpen = { searchActive = true }, onClose = { searchActive = false; query = "" },
            placeholder = /* today's search placeholder */,
        ),
        content = { padding -> LazyVerticalGrid(Fixed(3), …padding…) { items(members){ MemberTile(...) } } },
    ),
)
```
The private `CollectionDetailHeader` **is dropped** (its title/back/search behavior now lives in
`DefaultHeader`; its actions move into the `actions` lambda). Popups (`showSyncPanel`/`showAdd`/
`showDelete`) + `collection==null` early return + `members` filtering stay **unchanged** after resp. before
the `detail` call. `MemberTile` unchanged. Screen signature unchanged.

> **Sync anchor:** the sync popup anchors at the position of the sync icon (`onSyncAnchor: (IntOffset)`). The
> icon now lives in the `actions` lambda — the `onGloballyPositioned`/anchor mechanism moves along 1:1.

### 4.7 E-Ink invariants (host-enforced)

No new motion/accent path. The search field appears instantly (no fade); `DefaultHeader` uses the
existing tokens. Host-enforced, not a pack matter.

## 5. Swap proof / preview

Migrate `HeaderSlotPreview.kt` (exists) to the new `HeaderState` form: the alternative header now takes
`HeaderState`. **Additionally** show one preview case with `search = HeaderSearch(active=true,…)` (proves the
search capability). Debug only. (If simpler: minimally adjust the existing preview + add a second
`@Preview` for the search state.)

## 6. Tests

- **Pure (`SlotFallbackTest.kt`):** switch the two header tests to `resolved.headerSlot` (instead of
  `resolved.header`), `assertSame(DefaultSlots.header, UiSlots.resolve(UiSlotPack()).headerSlot)` + override.
  The other six regions untouched. (Optional: a test that the compat extension is not needed for assertSame — do not enforce.)
- **E2E (emulator `eink_test`, test Komga connected):**
  - Open a collection (collections tab): header = standard bar (title/back/add/sync/delete) + magnifier;
    member grid below **unchanged**. Tap magnifier → search field appears, typing filters the members,
    closing returns to the title. Add/Sync/Delete work.
  - Open a series + a group: SeriesDetail/GroupBrowse **unchanged** (search=null, compat path).

## 7. Acceptance

- `HeaderState`/`HeaderSearch` + `DefaultHeader` (search-capable); `HeaderSlot` HeaderState-based; compat
  extension `ResolvedSlots.header(title,onBack,actions)`. The 4 productive call sites + preview **textually
  unchanged**.
- `DetailScaffoldState.search` passed through; `DefaultDetailScaffold` calls `headerSlot(HeaderState(...))`.
  SeriesDetail/GroupBrowse behavior-identical.
- `CollectionDetailScreen` uses `detail`+`header` slot; `CollectionDetailHeader` dropped; popups/filter/
  MemberTile unchanged; search behavior (title↔field) behavior-identical. Screen signature unchanged.
- Pure tests green. Compile green (all header consumers). E2E shown.
- `architecture-seams.md` (header region now a HeaderState surface with optional search; `detail` passes
  search through) + `big-picture-and-goals.md` (D1 **complete**: all three detail routes modular) + memory
  roadmap updated in the same commit.

## 8. Not in D1.1 (YAGNI)

`MemberTile` → its own later `member`-tiles region. No `DetailShell`, no hero-as-surface, no user
override, no `ui-api` module. No change to HomeHeader/HomeHeaderSearch (own region).

## References

Roadmap `…complete-ui-modularity-roadmap.md` · D1 spec `…detail-routes-modular-D1.md` (086f612) ·
`architecture-seams.md` · `komga-plugins` skill · `HomeHeader.kt` (`HomeHeaderSearch` model). Afterwards: **C1**
(reader chrome fully modular).
