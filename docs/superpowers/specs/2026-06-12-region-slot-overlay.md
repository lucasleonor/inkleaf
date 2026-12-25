# Region slot R4: `overlay` (reader chrome menu bar) — Design spec

**As of:** 2026-06-12 · **Status:** Design (not yet built) · **Sub-project R4** of the
roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`

> **Self-contained:** a fresh session without conversation context can implement this. Before building, read:
> `komga-plugins` skill (capability recipe, pillar 3), `architecture-seams.md` (UI slot seam **+** seam B/
> `Viewer` contract), `animation-gating.md` + `eink-design-language.md` (overlay is E-Ink-critical).
> **Direct model:** the already-built regions **tiles** (R3, `git show 93f631a`) + **settings** (R2)
> in `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt`. R4 is the same pattern for the
> sixth and **last** region slot — with **one Compose gotcha** (BoxScope receiver, §5.2).

## 1. Goal

Put the **toggleable reader chrome menu bar** (`ReaderChromeOverlay` — the floating bar at the top with
back · title · reader-specific actions · home · settings) behind a named, addressable
**`overlay` region**. A UI pack can render this bar differently (different layout, burger menu,
different shortcut arrangement) without the readers or the `ReaderScaffold` skeleton changing.
Sixth region after **header · homeHeader · dialog · settings · tiles** — the last of the region-slot series.

## 2. The cut — the chrome menu bar, not the whole scaffold

**R4 slot-ifies exactly the top chrome menu bar (`ReaderChromeOverlay`).** Deliberately the **narrow
variant** — consistent with the predecessor regions (one component each) and as a first, isolated
step toward C1 (》modular reader chrome《), which later makes the **whole** skeleton + tap zones + footer
declarative.

- **R4 (now):** the toggleable top menu bar = `overlay` region.
- **NOT in R4 (→ C1):** the tap zones (`tapModifier`, third-based navigation), the status footer
  (`ReaderStatusBar`/`footer` lambda, reader-specific), the `persistentBars` (novel bars), the
  tap-zone hints, the start hint. These stay host-controlled in the `ReaderScaffold`.
- **Reader engines + `Viewer` seam untouched:** `chrome.chromeVisible`/`toggleChrome`/`navigateTo`/
  `refreshScheduler` (seam B) stay exactly as they are. The slot only affects the *appearance* of the bar.

## 3. Starting point (current, verified)

- **`app/.../ui/reader/ReaderChrome.kt`** — `ReaderChromeOverlay` (lines 64-113) is a
  **`BoxScope` extension composable**:
  ```kotlin
  @Composable
  fun BoxScope.ReaderChromeOverlay(
      visible: Boolean,
      title: String,
      onBack: () -> Unit,
      onHome: () -> Unit,
      onSettings: () -> Unit,
      actions: @Composable RowScope.() -> Unit = {},
  ) {
      if (!visible) return
      // Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(readerOverlayScrim(Black,0.45f))
      //     .displayCutoutPadding().padding(12,10)) { Back · Title(weight 1f) · actions() · Home · Settings }
  }
  ```
  It positions itself via `Modifier.align(Alignment.TopCenter)` **in the parent `Box`** → hence the
  `BoxScope` binding. Background via `readerOverlayScrim(Color.Black, 0.45f)` (opaque on E-Ink,
  half-transparent on smartphone — **host-enforced E-Ink invariant, stays**). The Home+Settings
  shortcuts live here in *one* place (no reader builds its own).
  - **`readerOverlayScrim`** (lines 50-52), **`ReaderStatusBar`** (lines 122-135) and the other helpers in the
    file stay **untouched**.
- **`app/.../ui/reader/ReaderScaffold.kt`** — `ReaderScaffold(...)` (lines 39-113) calls, inside the outer
  `Box(modifier.fillMaxSize().background(...))` (BoxScope), among others:
  ```kotlin
  ReaderChromeOverlay(visible = chromeVisible, title = title, onBack = onBack, onHome = onHome,
                      onSettings = onSettings, actions = actions)
  ```
  `chromeVisible` comes from `chrome.chromeVisible.collectAsState()`. All 5 reader screens build on
  `ReaderScaffold` (centralized, no parallel lines). **This is the only call site of
  `ReaderChromeOverlay`** (verify via `grep`).
- **`UiSlots.kt`** — carries header+homeHeader+dialog+settings+tiles; already imports from `ui.home`,
  `ui.settings`, `ui.components` → import from `ui.reader` is regular.
- **`SlotFallbackTest.kt`** — pure resolver tests (`assertSame`), 2 per region, **real umlauts**.

## 4. Design

### 4.1 Capability surface `ReaderOverlayState` (in `ReaderChrome.kt`)

```kotlin
/** Capability surface of the reader chrome menu bar: title + navigation/shortcut callbacks + the
 *  reader-specific actions. An [OverlaySlot] pack arranges the bar from this. Visibility
 *  (chromeVisible) + the E-Ink scrim are host-enforced, not part of this. */
data class ReaderOverlayState(
    val title: String,
    val onBack: () -> Unit,
    val onHome: () -> Unit,
    val onSettings: () -> Unit,
    val actions: @Composable RowScope.() -> Unit,
)
```

> **No `visible` in the surface:** visibility belongs to the host (`ReaderScaffold` renders the bar
> only when `chromeVisible` — see §5.3), just like the footer is already host-gated today. That keeps the
> surface clean and consistent with settings/tiles (no layout/state flag in the surface).

### 4.2 `DefaultReaderOverlay` — the verbatim-extracted Onyx renderer (in `ReaderChrome.kt`)

```kotlin
@Composable
fun BoxScope.DefaultReaderOverlay(state: ReaderOverlayState) { … }
```
Body = the **verbatim** `Row` block extracted from today's `ReaderChromeOverlay` (reads `state.title`/
`state.onBack`/…/`state.actions`), **without** the `visible` parameter and **without** the `if (!visible) return`
(visibility is now gated by the host). Stays a **`BoxScope` extension** (because of
`Modifier.align(Alignment.TopCenter)`). `readerOverlayScrim`/`displayCutoutPadding`/padding/shortcuts
unchanged.

> **`ReaderChromeOverlay` is dropped** and replaced by `DefaultReaderOverlay` — there is only the one
> call site (scaffold), which is switched to the slot.

### 4.3 Slot contract in `UiSlots.kt` (additive)

```kotlin
/** Contract of the reader chrome menu bar. BoxScope extension, because the bar positions itself
 *  via align(TopCenter) in the reader Box. A pack renders the bar from [ReaderOverlayState]. */
typealias OverlaySlot = @Composable BoxScope.(state: ReaderOverlayState) -> Unit
```
- `UiSlotPack(header, homeHeader, dialog, settings, tiles, overlay: OverlaySlot? = null)`
- `ResolvedSlots(header, homeHeader, dialog, settings, tiles, overlay: OverlaySlot)`
- `UiSlots.resolve`: `overlay = pack.overlay ?: DefaultSlots.overlay`
- `DefaultSlots.overlay: OverlaySlot = { state -> DefaultReaderOverlay(state) }` — the lambda receiver is
  `BoxScope`, so `DefaultReaderOverlay(state)` calls the BoxScope extension with the implicit receiver
  (imports: `androidx.compose.foundation.layout.BoxScope`, `ReaderOverlayState`, `DefaultReaderOverlay`).
- Update the class KDoc at the top to "header + homeHeader + dialog + settings + tiles + overlay = **all six**
  region slots built" (the conceptual list was header·overlay·tiles·nav·settings·dialog;
  `nav` stayed out / is part of the shell pack — state that clearly in the KDoc, do not claim as open
  what is solved elsewhere).

### 4.4 E-Ink invariants (host-enforced)

`readerOverlayScrim` (opaque on E-Ink / half-transparent on smartphone) + the fact that the bar carries **no
own animation** (it appears/disappears instantly with `chromeVisible` — animation gating lives
in the scaffold/`AnimatedVisibility` paths, not in the bar) stay **in the default + host-enforced**. The
slot only provides structure/arrangement. A pack cannot bypass the motion/scrim policy.

## 5. Rework `ReaderScaffold`

### 5.1 Switch the call site
Replace the `ReaderChromeOverlay(visible = chromeVisible, …)` call (lines 95-102) with a
**host-gated** slot resolution in the same `Box` (BoxScope):
```kotlin
if (chromeVisible) {
    LocalResolvedSlots.current.overlay(
        ReaderOverlayState(title = title, onBack = onBack, onHome = onHome,
                           onSettings = onSettings, actions = actions),
    )
}
```
Add imports `com.komgareader.app.ui.slots.LocalResolvedSlots` + `ReaderOverlayState`.

### 5.2 ⚠️ BoxScope receiver gotcha
`overlay` is `BoxScope.(ReaderOverlayState) -> Unit`. The call sits **inside** the scaffold `Box {}`
(whose content lambda has `this: BoxScope`), so the needed `BoxScope` receiver is available as implicit
`this` — `LocalResolvedSlots.current.overlay(state)` should compile directly. **If the
Kotlin compiler does not pick up the implicit receiver for the function value**, make it explicit:
```kotlin
val slots = LocalResolvedSlots.current
with(slots) { this@<BoxLabel>.overlay(state) }   // or: Box content receiver via run { }
```
Verify via `./gradlew :app:compileDebugKotlin` — the build is the arbiter. **Do not** change the design
(surface/typealias stay), only adjust the call syntax until it compiles.

### 5.3 Behavior stays the same
Before: `ReaderChromeOverlay(visible=chromeVisible)` → internally `if(!visible) return`. After:
`if (chromeVisible) overlay(state)`. **Identical** — bar visible iff `chromeVisible`. Footer/hints/
tap zones unchanged, host-gated.

## 6. Swap proof (debug preview, no user setting)

`app/src/debug/kotlin/com/komgareader/app/ui/reader/OverlaySlotPreview.kt`: an `AlternativeReaderOverlay`
(`OverlaySlot`, BoxScope extension) with a **different arrangement** — e.g. title centered, shortcuts on the left —
plus `@Preview` showing `LocalResolvedSlots provides UiSlots.resolve(UiSlotPack(overlay = AlternativeReaderOverlay))`
inside a `Box { … }` (BoxScope for the extension). Fake `ReaderOverlayState`. Analogous to
`TileSlotPreview.kt`/`SettingsSlotPreview.kt` (read one of them as a template). Document omitted capabilities in the
KDoc (R1-R3 lesson).

## 7. Tests

- **Pure (extend `SlotFallbackTest.kt`):** two tests analogous to tiles — a missing `overlay` slot falls back
  to `DefaultSlots.overlay` (`assertSame`); a supplied one overrides. Update the KDoc header (all six regions).
  > Note: `OverlaySlot`/`DefaultSlots.overlay` are `BoxScope` extension function values — `assertSame`
  > on the reference works like for the other slots (no Compose call needed).
- **E2E (emulator `eink_test`, 1264×1680, test Komga connected):** open a reader (series → Read),
  tap center → the chrome menu bar appears **unchanged** (black bar at top: back · title ·
  home · settings). Tap center again → it disappears. Behavior/pixel-identical to before.

## 8. Acceptance

- `ReaderChromeOverlay` → `DefaultReaderOverlay(state)` (verbatim, without `visible`); `ReaderScaffold` renders
  the bar via `LocalResolvedSlots.current.overlay(...)`, host-gated with `chromeVisible`.
- `UiSlotPack`/`ResolvedSlots`/`DefaultSlots`/`UiSlots.resolve` carry `overlay` additively; the five
  existing regions untouched. **All six region slots built.**
- `readerOverlayScrim`/`ReaderStatusBar`/tap zones/`persistentBars`/hints untouched. Reader engines +
  `Viewer` seam untouched. Pure fallback tests green. Swap preview compiles. E2E pixel-identical.
- `architecture-seams.md` (UI slot seam: "six/all regions built") + `big-picture-and-goals.md` roadmap
  (region slots complete, next sub-project = D1/C1) + memory roadmap updated in the same commit.

## 9. Not in R4 (YAGNI)

No user overlay override, no `ui-api` module. **No** slot-ification of tap zones, footer
(`ReaderStatusBar`), `persistentBars`, hints — that is C1 (reader chrome fully modular, declarative
UI-plugin form). No change to the reader screens, the `Viewer` contract or the `RefreshScheduler`.

## References

Roadmap `2026-06-12-complete-ui-modularity-roadmap.md` · `architecture-seams.md` (UI slot seam + seam B/
`Viewer`) · `komga-plugins` skill (capability recipe) · `animation-gating.md`/`eink-design-language.md` ·
model builds R3 `tiles` (93f631a) + R2 `settings`. Successor: **C1** (reader chrome fully modular).
