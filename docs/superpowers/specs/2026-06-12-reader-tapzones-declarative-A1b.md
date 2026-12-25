# A1b: reader chrome declarative — `tapModifier` → `ReaderTapZones` descriptor — design spec

**Date:** 2026-06-12 · **Status:** Design (built directly) · **Sub-project A1b** of the
roadmap `…complete-ui-modularity-roadmap.md`. Successor of **C1** (readerChrome region), predecessor of L1/L2.

> **Self-contained.** Read first: `architecture-seams.md` (readerChrome region/seam B), `big-picture-and-goals.md`
> (ui-modularity → "reader chrome declarative", declarative-instead-of-opaque). Module state: `ReaderScaffoldState` lives
> in `:ui-api` (`com.komgareader.ui.slots`), renderer/wrapper in `app/ui/reader/ReaderScaffold.kt` (A1).

## 1. Goal

Eliminate the last opaque spot of the readerChrome region: `ReaderScaffoldState.tapModifier: Modifier?` is
an **arbitrary modifier** (any geometry, any gesture) — a declarative/external pack could never rebuild it.
A1b replaces it with a **finite data descriptor** `ReaderTapZones`: the **geometry belongs to the host**
(today: horizontal thirds), the screen/pack supplies **only the action per zone** (data, no modifier).
That is the "tap-zone→action" form from the big picture (declarative, no opaque blob), in-tree — the
external/enum form follows with L1/L2.

## 2. Contract (new, `:ui-api`, `com.komgareader.ui.slots`)

New file `ui-api/src/main/kotlin/com/komgareader/ui/slots/ReaderTapZones.kt`:
```kotlin
/**
 * Declarative tap-zone description of the reader region. The **geometry belongs to the host**
 * (finite vocabulary), the screen/pack supplies only the **action** per zone — no opaque
 * modifier. Replaces the former bespoke `tapModifier`. Extensible additively: more geometries
 * (halves, quadrants) are added as new cases without breaking existing ones.
 */
sealed interface ReaderTapZones {
    /** Horizontal thirds: left/center/right → one action each. Today the only geometry. */
    data class HorizontalThirds(
        val left: () -> Unit,
        val center: () -> Unit,
        val right: () -> Unit,
    ) : ReaderTapZones
}

/**
 * Pure zone dispatch: calls the matching zone action based on the **normalized** tap fraction
 * (x/width ∈ [0,1]). Geometry in exactly one place → unit-testable without Compose
 * (see `ReaderTapZonesTest`). Boundaries as before: < 1/3 left, > 2/3 right, else center.
 */
fun ReaderTapZones.HorizontalThirds.dispatch(xFraction: Float) = when {
    xFraction < 1f / 3f -> left()
    xFraction > 2f / 3f -> right()
    else -> center()
}
```

`ReaderScaffoldState` (`com.komgareader.ui.slots`): field `tapModifier: Modifier?` **→** `tapZones: ReaderTapZones?`.
`null` = the screen handles taps **itself** (escape hatch for comic panel hit-test/zoom) → **no** host tap layer.
Adjust KDoc; remove the now-unused `Modifier` import in the surface file if it becomes dead.

## 3. Host (`app/ui/reader/ReaderScaffold.kt`)

**Wrapper `ReaderScaffold(...)`:**
- Param `tapModifier: Modifier? = null` **→** `tapZones: ReaderTapZones? = ReaderTapZones.HorizontalThirds(onPrev, chrome::toggleChrome, onNext)`
  (default arg references the preceding params — standard thirds navigation, behavior-identical to the old
  "no tapModifier" case for Paged/Epub/Novel).
- Param `showTapZoneHints: Boolean = tapModifier == null` **→** `= true` (the standard thirds readers want hints;
  bespoke readers set `false` explicitly — see §4).
- State construction: `tapModifier = tapModifier` **→** `tapZones = tapZones`.

**`DefaultReaderScaffold`:** replace the `val taps = state.tapModifier ?: Modifier…detectTapGestures{…}` block with:
```kotlin
// Tap zones: the geometry (thirds) belongs to the host; the screen supplies the actions.
// null = the screen handles taps itself (Comic) → no tap layer.
when (val zones = state.tapZones) {
    is ReaderTapZones.HorizontalThirds -> Box(
        Modifier.fillMaxSize().pointerInput(zones) {
            detectTapGestures { offset -> zones.dispatch(offset.x / size.width.toFloat()) }
        },
    )
    null -> Unit
}
```
Imports: add `ReaderTapZones` + `dispatch`; `detectTapGestures`/`pointerInput`/`fillMaxSize` stay in use.
**Behavior/layer-identical:** the former empty `Box(taps)` layer (Comic: empty modifier = no interception)
now corresponds to the `null` branch (no layer) — both intercept nothing, visible z-order unchanged.

## 4. The five readers

| Reader | Change |
|---|---|
| **PagedReaderScreen** | **none** — no tap arg → default thirds (`onPrev`/toggle/`onNext`) + hints. Call site unchanged. |
| **EpubReaderScreen** | **none** — like Paged. |
| **NovelReaderScreen** | **none** — like Paged (`onPrev`/`onNext` = prev/next page). |
| **WebtoonReaderScreen** | `tapModifier = Modifier…pointerInput(eink,pageCount){…}` **→** `tapZones = if (eink) HorizontalThirds(left={scope.launch{jumpFrame(-1)}}, center={chrome.toggleChrome()}, right={scope.launch{jumpFrame(1)}}) else HorizontalThirds(toggle,toggle,toggle)` (all three = `{ chrome.toggleChrome() }`). Plus `showTapZoneHints = false`. `onPrev={}`/`onNext={}` stay. Remove dead imports (`detectTapGestures`/`pointerInput`), import `ReaderTapZones`. |
| **ComicReaderScreen** | `tapModifier = Modifier` **→** `tapZones = null` + `showTapZoneHints = false`. The bespoke tap handling in the content lambda (panel hit-test/zoom, needs viewport geometry) stays **unchanged** = the escape hatch. |

> Hardware buttons (volume) are a **separate path** (`MainActivity`/VMs) — A1b does **not** touch them.

## 5. Tests

New `ui-api/src/test/kotlin/com/komgareader/ui/slots/ReaderTapZonesTest.kt` (pure JVM, JUnit5, real umlauts):
- left third fraction (e.g. 0.1) calls `left`, not `center`/`right`.
- middle fraction (0.5) calls `center`.
- right fraction (0.9) calls `right`.
- boundaries: just < 1/3 → left, just > 2/3 → right, exactly 1/3 and 2/3 → center (boundary behavior like `<`/`>`).
- (check actions via recorded `var fired` — no Compose needed.)

## 6. Acceptance

- `ReaderTapZones` (sealed, `HorizontalThirds`) + `dispatch` in `:ui-api`; `ReaderScaffoldState.tapZones` instead of
  `tapModifier`. Host interprets the geometry in **one** place. Comic opt-out via `null`.
- `./gradlew :ui-api:test :app:assembleDebug` green. `ReaderTapZonesTest` green.
- **E2E** (emulator `eink_test`): Paged/Comic reader — left tap = previous page, right tap = next, center =
  toggle chrome; hints appear on the standard readers, **not** on Webtoon/Comic; comic panel zoom
  (guided) unchanged. Behavior-identical to before.
- **docs-match-code (same branch):** `architecture-seams.md` (readerChrome region: `tapModifier` → declarative
  `ReaderTapZones`, comic escape hatch via `null`), `big-picture-and-goals.md` (reader chrome declarative: A1b from
  target → actual; only the external loader L1/L2 + enum action form remain open), memory roadmap [[ui-modularity-roadmap]].

## 7. Not in A1b (YAGNI)

**No** enum action vocabulary (`TapAction { PREV_PAGE … }`) — actions stay callbacks (in-tree); the
enum/external-descriptor form comes with L1/L2. **No** new geometry (halves/quadrants — additive when
needed). **No** RTL implementation (`ReadingDirection.RTL` currently reaches no reader — separate). **No**
touching hardware buttons, comic panel hit-test, or the refresh/seam-B paths.

## References

Roadmap `…complete-ui-modularity-roadmap.md` · `architecture-seams.md` (readerChrome/C1) ·
`big-picture-and-goals.md` (ui-modularity). Successor: **L1/L2** (external pack loader + enum/descriptor form).
