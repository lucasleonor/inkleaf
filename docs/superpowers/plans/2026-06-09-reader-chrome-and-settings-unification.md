# Reader-Chrome & Settings Unification — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Extend the reader chrome with shared [Home][Settings] shortcuts, open the Settings page DRY from every reader (with session-scoped back-to-reader), show the novel typography settings as ONE reusable component in the main Settings **and** the in-reader panel, plus a divider fix.

**Architecture:** All variability stays behind the existing seams. Readers share `ReaderScaffold`/`Viewer` (shared chrome) → the new buttons live there, not per reader (`shared-structure-before-variants.md`). The typo settings become a **stateless** component (values + callbacks) that writes against the same `SettingsRepository` in both mount points — DRY, plugin-/modular-UI-conform. Settings-from-the-reader is a **Compose navigation route** on top of the reader; the back stack makes the session scoping automatic (new reader/series → old route gone → button gone).

**Tech Stack:** Kotlin · Jetpack Compose · Navigation-Compose · Hilt · `SettingsRepository`/`SettingsViewModel`/`NovelReaderViewModel` · `EinkModal`/`AppIcons`/`EinkTokens` · Emulator `eink_test` (1264×1680@300).

**User decision (2026-06-09):** Typo settings = **one component, both places** (main Settings + in-reader panel). TOC + search stay dedicated in-reader buttons (per-book navigation, no global settings).

**Order & dependencies:** A (divider) and B (home icon) independent, first. C (novel settings DRY) independent. D (chrome buttons) needs B. E (settings route + back) needs D (the settings button opens the route).

**Current state (verified via Explore map):**
- `ReaderScaffold(chrome, title, onBack, onPrev, onNext, …, actions: @Composable RowScope.() -> Unit = {}, …)` → `ReaderChromeOverlay(visible, title, onBack, actions)`. All 4 readers use `ReaderScaffold`. `actions` = top-right slot.
- `ReaderRoute(onBack, …)` passes `onBack` to every reader. NavHost in `MainActivity.kt`; Settings is a **tab in HomeScreen**, not a route.
- Novel settings: `NovelTypoPanel.kt` (7 settings: fontSizeEm, lineHeight, fontWeight, marginPreset, textAlign, hyphenationLang, fontFamily), all global via `SettingsRepository` (7 flows + 7 setters). `NovelReaderViewModel` reads them (`reflowConfig` combine) + has setters. `SettingsViewModel` does **not** have them yet.
- `AppIcons.Home` missing; `AppIcons.Settings`/`AppIcons.Back` exist.
- Bottom bar `EinkBottomBar` is a **floating** bar (margins+radius); height via `LocalContentBottomInset`. Settings content padded `bottom = LocalContentBottomInset`.

---

## Part A — Shorten the settings divider at the bottom (divider shows through under the menu bar)

**Problem:** A divider at the bottom end of the settings content spans the full width and shows through next to/under the floating `EinkBottomBar`.

**Files:**
- Inspect: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsScreen.kt`, `SettingsSections.kt`, `app/.../ui/components/EinkComponents.kt` (`SettingsGroup`/divider)
- Modify: the file that renders the questionable bottom divider

- [ ] **Step A1: Locate the bleed-through divider**

`grep -rn "HorizontalDivider\|Divider(" app/src/main/kotlin/com/komgareader/app/ui/settings/`. Find the divider that sits **at the bottom end** of the scrolling content (resp. between the last section and the bar). Check visually on the emulator which one is meant (between sections via `SettingsGroup`, or a separator in the accordion/master-detail). Note file+line.

- [ ] **Step A2: Indent / shorten the divider horizontally**

Give the affected divider a horizontal inset so it **no longer** pulls the full width under the floating bar — analogous to the bar margin (`EinkBottomBar` uses `start=5.dp, end=5.dp`). Concretely: give the divider `Modifier.padding(horizontal = …)` (e.g. matching the screen/bar margin), **or** if it is the bottom-most separator, remove it/replace it with sufficient bottom spacing. Use tokens, no magic dp (check existing `EinkTokens`; if needed introduce a named constant). Do not change the other (upper) dividers.

- [ ] **Step A3: Emulator verification**

`emulator-5554`: open Settings, scroll all the way down — the bottom divider no longer shows through under/beside the menu bar. Screenshot before/after.

- [ ] **Step A4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings
git commit -m "fix(settings): indent bottom divider — no longer shows through under the menu bar"
```

---

## Part B — Add `AppIcons.Home` (Lucide)

**Files:**
- Modify: `tools/icons/icon-set.mjs` (glyph list), generates `app/.../ui/icons/LucideIcons.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/icons/AppIcons.kt` (semantic entry)

- [ ] **Step B1: Add Lucide "house" to the generator**

In `tools/icons/icon-set.mjs`, add the glyph `house` (lucide.dev/icons/house) — exactly in the format of the existing entries (name + optional alias). Do NOT edit `LucideIcons.kt` by hand.

- [ ] **Step B2: Run the generator**

`cd tools/icons && npm run generate` (or the command named in the README/script). Expectation: `LucideIcons.kt` now contains `Home`/`House` as an `ImageVector` with the central `STROKE` constant.

- [ ] **Step B3: Set the semantic `AppIcons.Home` entry**

In `AppIcons.kt`: `val Home: ImageVector get() = LucideIcons.House` (adapt the glyph name to the generated name). Style = outline, consistent with the others.

- [ ] **Step B4: Compile + commit**

`./gradlew :app:compileDebugKotlin -q` (green).
```bash
git add tools/icons/icon-set.mjs app/src/main/kotlin/com/komgareader/app/ui/icons/
git commit -m "feat(icons): AppIcons.Home (Lucide house) for reader shortcut"
```

---

## Part C — Novel typography settings as ONE reusable component (DRY)

**Goal:** The 7 typo settings as a **stateless** composable (values + callbacks), used in (a) the in-reader panel and (b) the main Settings (reader section). Both write against the same `SettingsRepository`.

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/NovelTypographyControls.kt` (shared stateless UI)
- Modify: `app/.../ui/reader/NovelTypoPanel.kt` (now uses the shared component)
- Modify: `app/.../ui/settings/SettingsViewModel.kt` (novel settings flows + setters, delegating to `SettingsRepository`)
- Modify: `app/.../ui/settings/SettingsSections.kt` (reader section gets the typo controls) and if needed `SettingsContent.kt`
- Modify: `app/.../i18n/Strings.kt` if new labels are needed (otherwise reuse existing novel strings)
- Test: `app/src/test/.../settings/SettingsViewModelTest.kt` (new novel setters)

- [ ] **Step C1: Inventory of the novel settings UI**

Read `NovelTypoPanel.kt` completely: which sub-composables/steppers/choice rows, which callbacks (`onFontSize`, `onLineHeight`, `onFontWeight`, `onMargin`, `onTextAlign`, `onHyphenation`, `onFontFamily`), which value ranges/constants (FONT_MIN/MAX/STEP …). Read `NovelReaderViewModel` (setter names) and `SettingsRepository` (the 7 `novel*` flows + `setNovel*` setters). Note the exact signatures.

- [ ] **Step C2: Extract stateless `NovelTypographyControls`**

New file `NovelTypographyControls.kt` with a composable that takes **all** current values as parameters plus one callback each — the pure UI from `NovelTypoPanel` (steppers/choice rows/margin chips), without the dialog frame. E-Ink design language (tokens, `AppIcons`, no Material stock controls, animation gated). Signature e.g.:

```kotlin
@Composable
fun NovelTypographyControls(
    fontSizeEm: Float, onFontSize: (Float) -> Unit,
    lineHeight: Float, onLineHeight: (Float) -> Unit,
    fontWeight: Int, onFontWeight: (Int) -> Unit,
    marginPreset: String, onMargin: (String) -> Unit,
    textAlign: String, onTextAlign: (String) -> Unit,
    hyphenationLang: String, onHyphenation: (String) -> Unit,
    fontFamily: String, onFontFamily: (String) -> Unit,
    modifier: Modifier = Modifier,
)
```

- [ ] **Step C3: Switch `NovelTypoPanel` to the shared component**

`NovelTypoPanel` now renders only its dialog frame (`EinkInfoDialog`/`EinkModal`) + `NovelTypographyControls(...)`, wired to the `NovelReaderViewModel` setters (live tuning stays). No more duplicated UI. Behavior unchanged — verify on the emulator (changing the font in the reader takes effect immediately).

- [ ] **Step C4: Failing test — `SettingsViewModel` exposes novel settings**

In `SettingsViewModelTest.kt` (existing file from the connection feature): assert that `SettingsViewModel` mirrors the 7 novel flows and passes the setters through to the (fake) `SettingsRepository`, e.g.:

```kotlin
@Test fun setNovelFontSize_delegates_to_repository() = runTest {
    val repo = FakeSettingsRepository()
    val vm = SettingsViewModel(/* … repo … */)
    vm.setNovelFontSizeEm(1.4f)
    assertThat(repo.lastNovelFontSizeEm).isEqualTo(1.4f)
}
```
(Adopt the fake-repo pattern from the existing tests; adapt to the real setter names.)

- [ ] **Step C5: Extend `SettingsViewModel` with novel settings**

Mirror the 7 `novel*` flows as `StateFlow` (`stateIn`) and add 7 setters that delegate to `SettingsRepository.setNovel*` (in `viewModelScope`). **Do not** duplicate novel logic — facade only. Test green.

- [ ] **Step C6: Hang the typo controls into the main Settings**

In `SettingsSections.kt`, extend the **Reader** section (or a new sub-group "Typography", only visible when sensible) with `NovelTypographyControls(...)`, wired to the new `SettingsViewModel` setters. Labels via `i18n` (reuse existing novel strings; add missing ones in DE+EN). Respect the search `query` highlight like the other settings content.

- [ ] **Step C7: Verification**

`./gradlew :app:testDebugUnitTest --tests "*SettingsViewModelTest"` green. Emulator: (a) change font in main Settings → open novel reader → value applied; (b) change font in the in-reader panel → main Settings shows the same value (one source). Screenshots.

- [ ] **Step C8: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/NovelTypographyControls.kt app/src/main/kotlin/com/komgareader/app/ui/reader/NovelTypoPanel.kt app/src/main/kotlin/com/komgareader/app/ui/settings app/src/test/kotlin/com/komgareader/app/ui/settings app/src/main/kotlin/com/komgareader/app/i18n
git commit -m "feat(novel): typo settings as one component — in-reader panel + main settings (DRY)"
```

---

## Part D — Shared [Home][Settings] buttons in the reader chrome (all readers)

**Goal:** Top right in the reader overlay (shared via `ReaderScaffold`) two shortcuts: **Home** (left) and **Settings** (to its right). In **all** readers, because wired in the scaffold.

**Files:**
- Modify: `app/.../ui/reader/ReaderScaffold.kt` (new params `onHome`, `onSettings`)
- Modify: `app/.../ui/reader/ReaderChrome.kt` (`ReaderChromeOverlay` renders the shared buttons + the reader-specific `actions`)
- Modify: `app/.../ui/reader/ReaderRoute.kt` (passes `onHome`/`onSettings` to all reader screens; resp. to `ReaderScaffold`)
- Modify: all 4 reader screens (`Paged/Webtoon/Comic/NovelReaderScreen`) — if they call `ReaderScaffold` themselves, pass the new params through
- Modify: `app/.../MainActivity.kt` (provides `onHome`/`onSettings` to `ReaderRoute`)

- [ ] **Step D1: Extend `ReaderScaffold`/`ReaderChromeOverlay` with shared top-right buttons**

`ReaderScaffold` gets `onHome: () -> Unit` and `onSettings: () -> Unit`. `ReaderChromeOverlay` renders in the right area **first** the shared buttons `IconButton(AppIcons.Home, onClick=onHome)` and `IconButton(AppIcons.Settings, onClick=onSettings)`, **then** the reader-specific `actions()` (or vice versa — Home/Settings far right, decide consistently; buttons same size, 24dp, `tint = Color.White` like the back button in the overlay scrim). Neutrally tinted (actions, no accent). Order: **Home left, Settings to its right** (user requirement).

- [ ] **Step D2: Thread the callbacks through `ReaderRoute`**

`ReaderRoute` gets `onHome`/`onSettings` and passes them to every reader screen resp. directly to `ReaderScaffold`. The reader screens that call `ReaderScaffold` forward the params (NO logic per reader — only pass-through, same seam).

- [ ] **Step D3: Wire in `MainActivity`**

`onHome` = back to the `home` route (`nav.navigate("home")` with `popUpTo` etc., so the reader is left). `onSettings` = navigation to the new settings route (Part E) — until E exists, temporarily a TODO/placeholder like `onHome` or empty, **but** Part E in the same branch right after. (Order: D then E; D can compile with a placeholder `onSettings`, E fills it.)

- [ ] **Step D4: Emulator verification (all readers)**

Open one paged/webtoon/comic/novel reader each, show the chrome (tap center) → top right [Home][Settings] visible; Home returns to the library. Screenshots per reader.

- [ ] **Step D5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader app/src/main/kotlin/com/komgareader/app/MainActivity.kt
git commit -m "feat(reader): shared Home/Settings shortcuts in the reader chrome (all readers)"
```

---

## Part E — Settings from the reader as a full page (DRY) with session-scoped back-to-reader

**Goal:** The settings button in the reader opens the **same** `SettingsScreen` (DRY) as a route on top of the reader, with a **back button top-left in first position** in the top bar that leads back into the reader. As soon as another reader/series becomes active, the route is gone → no more back link (back-stack semantics).

**Files:**
- Modify: `app/.../MainActivity.kt` (new route `settings`, hosts `SettingsScreen` with back bar)
- Modify: `app/.../ui/settings/SettingsScreen.kt` OR a thin wrapper that supplies the top bar with back button (DRY: the same `SettingsScreen`, only in a scaffold with back bar)
- Inspect: how HomeScreen renders the settings tab (so the route variant uses the same content, not a duplicate)

- [ ] **Step E1: Understand settings hosting (find the DRY boundary)**

`SettingsScreen(query)` is today rendered in the HomeScreen tab (without its own top bar — the top bar is provided by HomeScreen). For the route you need the same `SettingsScreen` **plus** a top bar with back button. Plan the thinnest DRY cut: a `SettingsRoute` composable that renders a `Scaffold`/`SubPageScaffold` with top bar (back button left, first position) + `SettingsScreen(query)` in the body. **No** duplicate of `SettingsScreen`.

- [ ] **Step E2: Add the `settings` route**

In the `MainActivity` NavHost: `composable("settings") { SettingsRoute(onBack = { nav.popBackStack() }) }`. The reader's `onSettings` (Part D3) becomes `{ nav.navigate("settings") }` — the route is **pushed on top of** the reader, the back stack keeps the reader underneath.

- [ ] **Step E3: `SettingsRoute` with back bar (DRY)**

`SettingsRoute(onBack)` = `SubPageScaffold`/`Scaffold` with top bar: **back button (`AppIcons.Back`) left in first position** → `onBack` (back into the reader "to the left"), title = settings title, body = `SettingsScreen(query)` (the same component as in the tab). Optionally the top-bar search like in the tab. E-Ink design language.

- [ ] **Step E4: Verify session scoping (back stack)**

Since the route lies on top of the reader: reader → settings → back lands in the same reader (same page/position). Reader → settings → home → open series B → reader B: the old reader-A entry is no longer under a settings route; if you open settings now, back leads into reader B (the current one). If settings is reached via the **bottom tab** (in HomeScreen), there is **no** back-to-reader button (that is the tab variant, not the route). Exactly the desired behavior — play through on the emulator.

- [ ] **Step E5: Emulator E2E**

(a) Open reader → settings button → full settings page with back arrow top left → back → back in the reader at the same position. (b) Change a typo setting there → back in the novel reader → applied. (c) Settings opened via the bottom tab have **no** back-to-reader button. Screenshots.

- [ ] **Step E6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/MainActivity.kt app/src/main/kotlin/com/komgareader/app/ui/settings
git commit -m "feat(reader): settings button opens the full settings page (DRY) with back-to-reader"
```

---

## Self-review (against the requirement)

- **Divider at the bottom shorter:** Part A. ✓
- **Entire novel typo settings DRY in main settings + reader (one component):** Part C (user choice "both places"). TOC/search stay in-reader. ✓
- **In all readers Home + Settings top right (Home left, Settings right):** Part D (in the shared `ReaderScaffold`). ✓
- **Settings button → same settings page (DRY) with back button top-left in first position, session-scoped:** Part E. ✓
- **Home icon:** Part B (was missing). ✓

**Cross-cutting invariants:** E-Ink design language (`EinkModal`/`AppIcons`/tokens, neutral action icons, animation gated) · shared structure instead of N-fold (`ReaderScaffold`, one typo component) · DRY settings (one `SettingsScreen`, one typo component, one `SettingsRepository` source) · i18n DE+EN · test-driven for the `SettingsViewModel` novel setters · emulator proof per visible part · `docs-match-code` (update touched seam docs in the same commit, esp. when the reader chrome/`Viewer` seam is extended).
