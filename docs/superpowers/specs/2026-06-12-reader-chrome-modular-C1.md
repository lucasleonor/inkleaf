# C1: Reader chrome fully modular — `readerChrome` region slot — Design-Spec

**State:** 2026-06-12 · **Status:** Design (not built yet) · **Sub-project C1** of the
Roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`

> **Self-contained:** A fresh session without conversation context can implement this. Before building, read:
> `komga-plugins` skill (capability recipe), `architecture-seams.md` (UI slot seam **+ seam B / `Viewer`**),
> `shared-structure-before-variants.md`, `animation-gating.md`/`eink-design-language.md`. **Direct
> model:** the `detail` slot (`DetailScaffoldState`/`DefaultDetailScaffold`, `git show 086f612`) and the
> `overlay` slot (R4, `7f0b654`) in `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt`. C1 is
> the same slot pattern for the **whole reader scaffold** (`ReaderScaffold`).

## 1. Goal

Put the **entire reader chrome** (`ReaderScaffold` — black full-screen background, tap zones, tap hints,
status footer, persistentBars, start hint and the already slot-ified overlay) behind a named,
addressable **`readerChrome` region**. A UI pack can rearrange the whole reading chrome
(different tap-zone layout, different footer, different scaffold) **without** touching the reader engines or the
`Viewer` seam (seam B). Eighth/last of the "complete UI" core regions; the **declarative**
form (tap-zone→action descriptor) + **external** pack loader come **later** (A1/L1/L2).

## 2. The cut — the whole scaffold as ONE region; seam B stays out

**`readerChrome` slot-ifies the whole `ReaderScaffold`** (variant a). Consistent with `detail` (whole
scaffold as one region). The default renderer = today's `ReaderScaffold` body verbatim.

**The decisive cut — `Viewer` (seam B) does NOT belong in the pack surface.** `ReaderScaffold`
today uses `chrome: Viewer` **exclusively** for (1) `chrome.chromeVisible.collectAsState()` and
(2) `chrome.toggleChrome()` (center tap). `refreshScheduler`/`navigateTo`/`onPageSettled` are **not**
touched in `ReaderScaffold` (they live in the readers/`EinkReaderEffect`). Therefore the
capability surface carries the **derived** pieces `chromeVisible: Boolean` + `onToggleChrome: () -> Unit` —
**not** the `Viewer`. This keeps seam B fully out of the exchangeable surface (a chrome pack can
touch neither the refresh scheduler nor the engine navigation — host-/core-enforced).

- **Host-enforced (stays, NOT in the surface):** `Viewer`/`RefreshScheduler` (seam B), the
  E-Ink scrim policy (`readerOverlayScrim`/`LocalEinkMode`), the animation-gating decisions.
- **Pack-chosen (exchangeable, in the surface):** arrangement/look of the chrome from the named pieces.

## 3. Starting point (current, verified)

- **`app/.../ui/reader/ReaderScaffold.kt`** (lines 42-126):
  ```kotlin
  @Composable fun ReaderScaffold(
      chrome: Viewer, title: String, onBack/onHome/onSettings/onPrev/onNext: () -> Unit,
      modifier: Modifier = Modifier, background: Color = Color.Black,
      actions: @Composable RowScope.() -> Unit = {}, tapModifier: Modifier? = null,
      footer: (@Composable BoxScope.() -> Unit)? = null, persistentBars: (@Composable BoxScope.() -> Unit)? = null,
      showTapZoneHints: Boolean = tapModifier == null, content: @Composable () -> Unit,
  )
  ```
  Body: `val chromeVisible by chrome.chromeVisible.collectAsState()`; `Box(modifier.fillMaxSize().background(
  background)) { content(); tap zones(default thirds: onPrev/onNext/chrome.toggleChrome OR tapModifier);
  persistentBars?.invoke(this); if(chromeVisible&&showTapZoneHints) ReaderTapZoneHints(); if(chromeVisible){
  with(this){ LocalResolvedSlots.current.overlay(ReaderOverlayState(title,onBack,onHome,onSettings,actions)) } };
  if(footer!=null&&chromeVisible) footer(); ReaderStartHint(visible = startHintVisible && !chromeVisible) }`.
  **`chrome` is used ONLY for `chromeVisible` + `toggleChrome`** (verify via `grep` — no
  `refreshScheduler`/`navigateTo`/`onPageSettled` in the scaffold).
- **`Viewer`** (`app/.../ui/reader/Viewer.kt`): `interface Viewer { val chromeVisible: StateFlow<Boolean>;
  val refreshScheduler: RefreshScheduler; fun toggleChrome(); fun navigateTo(page); fun onPageSettled(page) }`.
  **Seam B — C1 does NOT touch it.**
- **5 readers call `ReaderScaffold(chrome=…, title=…, …)`** (`PagedReaderScreen`/`WebtoonReaderScreen`/
  `ComicReaderScreen`/`NovelReaderScreen`/`EpubReaderScreen`, each via `ReaderRoute.kt`). Differences:
  Paged/Epub default tap zones + `footer=ReaderStatusBar`; Webtoon `tapModifier`=frame-jump + footer;
  Comic `tapModifier`=Modifier (empty, panel hit-test inside content) + panel-toggle `actions`; Novel
  `background=White` + `persistentBars`=page header/footer + TOC/search/typo `actions`.
- **`ReaderChrome.kt` helpers** (`ReaderStatusBar`/`ReaderTapZoneHints`/`ReaderStartHint`/`ReaderInfoBar`/
  `readerOverlayScrim`/`DefaultReaderOverlay`): stay **unchanged** (used by the default resp. passed through
  as reader-specific lambdas).
- **`UiSlots.kt`** — seven regions (header/homeHeader/dialog/settings/tiles/overlay/detail).
- **`SlotFallbackTest.kt`** — pure resolver tests, 2 per region, real umlauts in the test names.

## 4. Design

### 4.1 capability surface `ReaderScaffoldState` (in `ReaderScaffold.kt`)

```kotlin
/** Capability surface of the whole reader chrome: the host-built pieces that a [ReaderChromeSlot] pack
 *  arranges. Does NOT carry the [Viewer] (seam B) — only the derived `chromeVisible`/`onToggleChrome`.
 *  Refresh/engine navigation + E-Ink scrim stay host-/core-enforced, not part of this. */
data class ReaderScaffoldState(
    val chromeVisible: Boolean,
    val onToggleChrome: () -> Unit,
    val title: String,
    val onBack: () -> Unit,
    val onHome: () -> Unit,
    val onSettings: () -> Unit,
    val onPrev: () -> Unit,
    val onNext: () -> Unit,
    val background: Color = Color.Black,
    val actions: @Composable RowScope.() -> Unit = {},
    val tapModifier: Modifier? = null,
    val footer: (@Composable BoxScope.() -> Unit)? = null,
    val persistentBars: (@Composable BoxScope.() -> Unit)? = null,
    val showTapZoneHints: Boolean = tapModifier == null,
    val content: @Composable () -> Unit,
)
```

### 4.2 `ReaderScaffold` becomes a thin host wrapper (signature unchanged → 5 readers untouched)

```kotlin
@Composable
fun ReaderScaffold(
    chrome: Viewer, title: String, onBack: () -> Unit, onHome: () -> Unit, onSettings: () -> Unit,
    onPrev: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier, background: Color = Color.Black,
    actions: @Composable RowScope.() -> Unit = {}, tapModifier: Modifier? = null,
    footer: (@Composable BoxScope.() -> Unit)? = null, persistentBars: (@Composable BoxScope.() -> Unit)? = null,
    showTapZoneHints: Boolean = tapModifier == null, content: @Composable () -> Unit,
) {
    val chromeVisible by chrome.chromeVisible.collectAsState()
    val state = ReaderScaffoldState(
        chromeVisible = chromeVisible, onToggleChrome = chrome::toggleChrome,
        title = title, onBack = onBack, onHome = onHome, onSettings = onSettings,
        onPrev = onPrev, onNext = onNext, background = background, actions = actions,
        tapModifier = tapModifier, footer = footer, persistentBars = persistentBars,
        showTapZoneHints = showTapZoneHints, content = content,
    )
    // `modifier` is host layout (reader-route padding etc.) — as a Box wrapper around the slot, not in the surface.
    Box(modifier) { LocalResolvedSlots.current.readerChrome(state) }
}
```
> **`modifier` handling:** Today `modifier` sits on the outer `Box(modifier.fillMaxSize()...)`. In the default,
> the renderer takes over `fillMaxSize().background(...)`. Check via `grep` whether a reader call site
> passes a non-trivial `modifier`; if none, the Box wrapper can go and the default
> does `fillMaxSize` itself (like `settings`/`detail`). Pragmatics: smallest behavior-identical form.

### 4.3 `DefaultReaderScaffold(state)` — the verbatim extracted renderer (in `ReaderScaffold.kt`)

The **verbatim** today's `ReaderScaffold` body, reading from `state.*` instead of parameters, and
`chrome.chromeVisible`/`chrome.toggleChrome()` replaced by `state.chromeVisible`/`state.onToggleChrome()`.
The inner overlay call stays `with(this) { LocalResolvedSlots.current.overlay(
ReaderOverlayState(state.title, state.onBack, state.onHome, state.onSettings, state.actions)) }` —
**the `overlay` slot stays in use by C1** (composition: the `readerChrome` default uses the
`overlay` region; a full chrome pack arranges that itself). Start hint/tap zones/footer/
persistentBars/hints **identical**.

### 4.4 Slot contract in `UiSlots.kt` (additive)

```kotlin
typealias ReaderChromeSlot = @Composable (state: ReaderScaffoldState) -> Unit
```
- `UiSlotPack(header, homeHeader, dialog, settings, tiles, overlay, detail, readerChrome: ReaderChromeSlot? = null)`
- `ResolvedSlots(…, readerChrome: ReaderChromeSlot)`
- `UiSlots.resolve`: `readerChrome = pack.readerChrome ?: DefaultSlots.readerChrome`
- `DefaultSlots.readerChrome: ReaderChromeSlot = { state -> DefaultReaderScaffold(state) }` (imports
  `ReaderScaffoldState`, `DefaultReaderScaffold` from `ui.reader`)
- Class KDoc at the top: classify `readerChrome` as the eighth region (the whole reader scaffold; engines/`Viewer`
  stay core, outside).

### 4.5 E-Ink invariants (host-enforced)

`readerOverlayScrim` (opaque on E-Ink) + the animation-gating paths (`ReaderStartHint` etc.) stay **in
the default + host-enforced**. The slot supplies only arrangement. Refresh (`RefreshScheduler`) is not in
the surface at all → a pack cannot bypass it.

## 5. Swap proof (debug preview, no user setting)

`app/src/debug/kotlin/com/komgareader/app/ui/reader/ReaderChromeSlotPreview.kt`: an
`AlternativeReaderChrome` (`ReaderChromeSlot`) with a **different arrangement** — e.g. footer on top instead of bottom,
or tap hints omitted, or a minimal frame — plus `@Preview` with `LocalResolvedSlots provides
UiSlots.resolve(UiSlotPack(readerChrome = AlternativeReaderChrome))` via a `DefaultReaderScaffold`
call with a fake `ReaderScaffoldState` (chromeVisible=true, dummy content). Document omitted capabilities in
the KDoc. Template: `app/src/debug/.../ui/reader/OverlaySlotPreview.kt`.

## 6. Tests

- **Pure (`SlotFallbackTest.kt`):** two tests analogous to detail — a missing `readerChrome` slot falls back to
  `DefaultSlots.readerChrome` (`assertSame`); a supplied one overrides. **Real umlauts** in the test names. Update the KDoc
  header (eight regions).
- **E2E (emulator `eink_test`, test Komga connected):** open a reader (series → Read) — the page renders
  **unchanged**; center tap → chrome (overlay on top + footer "X/N") appears **unchanged**; left/right
  tap turns the page. Cross-check on a second reader type (e.g. Novel: persistentBars header/footer; or Webtoon:
  frame-jump tap) that the reader-specific path (persistentBars/tapModifier) works **unchanged**.
  Behavior-/pixel-identical.

## 7. Acceptance

- `ReaderScaffoldState` + `DefaultReaderScaffold` in `ReaderScaffold.kt`; `ReaderScaffold(chrome, …)` is a
  thin wrapper → `LocalResolvedSlots.current.readerChrome(state)`. **All 5 reader call sites
  unchanged.** `Viewer` **not** in the surface (only `chromeVisible`/`onToggleChrome`); `refreshScheduler`
  nowhere in the surface.
- `UiSlotPack`/`ResolvedSlots`/`DefaultSlots`/`UiSlots.resolve` carry `readerChrome` additively; the seven
  existing regions untouched; the `overlay` slot keeps being used by the default.
- `DefaultReaderScaffold` behavior-/pixel-identical (shown via E2E, ≥2 reader types). `Viewer.kt`/
  `RefreshScheduler`/reader engines/`ReaderChrome.kt` helpers untouched. Pure fallback tests green. Swap
  preview compiles.
- `architecture-seams.md` (eighth region `readerChrome`; seam B stays out) + `big-picture-and-goals.md`
  roadmap (C1 built; declarative tap-zone form + external loader remain goals A1/L1/L2) + memory roadmap updated in
  the same commit.

## 8. Not in C1 (YAGNI)

**No** declarative tap-zone→action descriptor (stays bespoke `tapModifier` per reader — comes with
A1/descriptor + L1/L2 loader). **No** external APK pack loader, **no** `ui-api` module (the contract stays
in-tree). **No** change to `Viewer`/`RefreshScheduler`/the reader engines/`ReaderRoute` dispatch/the
`ReaderChrome.kt` helpers. No unification of the bespoke tap modifiers.

## References

Roadmap `…complete-ui-modularity-roadmap.md` · `architecture-seams.md` (UI slot seam + seam B/`Viewer`) ·
`komga-plugins` skill · model builds `detail` (086f612) + `overlay` (7f0b654). Later expansion stage:
**A1** (freeze `ui-api`) → declarative tap-zone descriptor → **L1/L2** (external pack loader).
