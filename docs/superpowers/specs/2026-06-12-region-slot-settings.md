# Region-Slot R2: `settings` (SettingsScreen scaffold) — Design-Spec

**State:** 2026-06-12 · **Status:** Design (not built yet) · **Sub-project R2** of the
Roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`

> **Self-contained:** A fresh session without conversation context can implement this. Before building, read:
> `komga-plugins` skill (capability recipe, pillar 3) and `architecture-seams.md` (UI slot seam).
> **Direct model in code:** R1 `dialog` (just built) + `homeHeader` — both in
> `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt`. R2 is exactly the same pattern for the
> fourth region. Before building, read the R1 build (`git show ad8f0cc`) as a reference.

## 1. Goal

Make the **settings scaffold** exchangeable: the master-detail/accordion arrangement (sidebar nav +
content host) goes behind a named, addressable **`settings` region**. A UI pack can
arrange the settings completely differently (e.g. a flat single list instead of a sidebar) without the individual
section **contents** changing. Fourth region after **header · homeHeader · dialog**.

## 2. The cut — what the slot swaps, what it does NOT swap

**The slot swaps the *layout skeleton*, not the section contents.** That is the decisive cut,
aligned with the already built slots:

- **Host-built (core, stays):** the list of `SettingsSection`s (each carries `id`/`icon`/`title`/
  `searchTerms` as **data** + `content: @Composable (query) -> Unit` as a **host-built** composable
  that owns its own modals/VMs). This is still built by `buildSettingsSections(strings, viewModel)`.
  The **pack never re-renders the section contents** — it places `section.content(query)` ("UI new,
  core logic same").
- **Pack-chosen (exchangeable):** *how* the sections are arranged/navigated — sidebar master-
  detail vs. accordion vs. flat list, the filter/empty-state presentation, the navigation state
  (which section is active/expanded). That is **layout-specific** and therefore belongs in the slot impl,
  **not** in the capability surface.

> **Why `selectedId`/`openId` are NOT in the surface:** a pack with a flat single-scroll list
> has no "active section" at all. Navigation state is owned by the respective layout impl (just as the
> `selectedId`-`rememberSaveable` today lives *in* `SettingsMasterDetail`, not in `SettingsScreen`).
> The surface therefore stays minimal: only the section data + the search query.

## 3. Starting point (current, verified)

- **`app/.../ui/settings/SettingsScreen.kt`** — `SettingsScreen(query, modifier, viewModel)` (lines 73-96)
  is the host: builds `sections = buildSettingsSections(s, viewModel)`, filters `visible` by `query`,
  shows the empty state, and branches in `BoxWithConstraints(modifier.fillMaxSize())` by width:
  `< 600.dp → SettingsAccordion`, otherwise `SettingsMasterDetail` (`>= 900.dp` larger sizing). The
  private helpers `SettingsMasterDetail`/`SettingsSidebar`/`SettingsAccordion` + `SettingsSizing`/
  `SizingMedium`/`SizingExpanded` all live in this file. The accordion animation is already gated via
  `LocalEinkMode` (host-enforced E-Ink invariant — stays in the default).
- **`app/.../ui/settings/SettingsSections.kt`** — `SettingsSectionId` enum, the `SettingsSection`
  data class (id/icon/title/searchTerms/scrollable/content) and `buildSettingsSections(s, viewModel)`.
  **Stays unchanged** — it is already the clean host-built "named pieces" list.
- **Two call sites** of `SettingsScreen`:
  - `HomeScreen.kt:322` → `SettingsScreen(query = …)` (no `modifier`).
  - `SettingsRoute.kt:38` → `SettingsScreen(query = "", modifier = Modifier.fillMaxSize().padding(padding))`
    — **passes `modifier`** (scaffold padding). ⇒ the `modifier` param **stays** on the host (unlike
    R1, where no call site used it and it was dropped).
- **`UiSlots.kt`** — today carries `header`+`homeHeader`+`dialog`: `UiSlotPack`, `ResolvedSlots`,
  `DefaultSlots`, pure `UiSlots.resolve`, `LocalResolvedSlots`.
- **`SlotFallbackTest.kt`** — pure resolver tests (`assertSame`), 2 per region.

## 4. Design

### 4.1 capability surface `SettingsState`

Minimal — the host-built sections + the query. Lives in `SettingsScreen.kt` (like `DialogState` in
`EinkModal.kt`).

```kotlin
/** Capability surface of the settings region: the host-built sections + the search query. A
 *  [SettingsSlot] pack arranges them (sidebar/accordion/flat) and owns the navigation state
 *  itself. Section contents (`section.content`) are host-built — the pack only places them, never
 *  rebuilds them. E-Ink invariants host-enforced, not part of this. */
data class SettingsState(
    val sections: List<SettingsSection>,
    val query: String,
)
```

> **Scoped-lambda note:** `section.content` is `@Composable (query: String) -> Unit` (no
> receiver) — simply call `section.content(state.query)`.

### 4.2 Host delegation — `SettingsScreen` becomes a thinner wrapper

`SettingsScreen` builds the surface and delegates to the slot. The two call sites stay **unchanged**.
The `modifier` is host layout (route padding), **not** part of the surface → as a Box wrapper around the
slot call. Today's render body (filter + empty + adaptive branch) moves **verbatim** into
`DefaultSettings`.

```kotlin
@Composable
fun SettingsScreen(
    query: String,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val sections = buildSettingsSections(s, viewModel)
    val state = SettingsState(sections, query)
    Box(modifier) {
        LocalResolvedSlots.current.settings(state)
    }
}
```

### 4.3 `DefaultSettings` — the verbatim extracted Onyx renderer

`@Composable fun DefaultSettings(state: SettingsState)` (in `SettingsScreen.kt`). Body = the **current**
`SettingsScreen` body from `val visible = …`, but:
- reads `state.sections`/`state.query` instead of the parameters
- `BoxWithConstraints(Modifier.fillMaxSize())` (the external `modifier` now sits on the host Box wrapper,
  here only `fillMaxSize` remains — behavior-identical, because the call-site `modifier` wraps the Box outside)
- the private helpers `SettingsMasterDetail`/`SettingsSidebar`/`SettingsAccordion` + the `SettingsSizing`
  constants stay **unchanged private** in the file and are used by `DefaultSettings`.

### 4.4 Slot contract in `UiSlots.kt` (additive)

```kotlin
typealias SettingsSlot = @Composable (state: SettingsState) -> Unit
```
- `UiSlotPack(header, homeHeader, dialog, settings: SettingsSlot? = null)`
- `ResolvedSlots(header, homeHeader, dialog, settings: SettingsSlot)`
- `UiSlots.resolve`: `settings = pack.settings ?: DefaultSlots.settings`
- `DefaultSlots.settings: SettingsSlot = { state -> DefaultSettings(state) }` (import `DefaultSettings`,
  `SettingsState`)
- Update the class KDoc at the top to "header + homeHeader + dialog + settings built", leave target regions
  (overlay/tiles/nav) untouched.

### 4.5 E-Ink invariants (host-enforced)

The accordion expand/collapse animation stays **gated via `LocalEinkMode`** (current behavior, in the
`DefaultSettings` path). Motion/accent via `LocalDisplayBehavior`/`LocalDesignTokens`/`LocalEinkMode`,
never in the pack. The slot supplies only arrangement/structure.

### 4.6 Swap proof (debug preview, no user setting)

`app/src/debug/kotlin/com/komgareader/app/ui/settings/SettingsSlotPreview.kt`: an `AlternativeSettings`
(`SettingsSlot`) with a **different arrangement** — e.g. a **flat single-scroll list** of all sections
(title header + `section.content(query)` one below the other, without sidebar/accordion) — plus a `@Preview`
that shows `LocalResolvedSlots provides UiSlots.resolve(UiSlotPack(settings = AlternativeSettings))` via a
`SettingsScreen` call. Proves: same surface, different skeleton, call site unchanged.
Analogous to `DialogSlotPreview.kt`/`HomeHeaderSlotPreview.kt`. (The preview can be fed with a small
fake `SettingsState` of 1-2 dummy `SettingsSection`s if `hiltViewModel()` is not available in the
preview.)

## 5. Tests

- **Pure (extend `SlotFallbackTest.kt`):** two tests analogous to dialog — a missing `settings` slot falls back
  to `DefaultSlots.settings` (`assertSame`); a supplied one overrides. Real umlauts in the
  test names (`if`/`back`/`overrides` — **not** ae/oe/ue/ss transliterations; R1 review lesson). Update the KDoc header to
  "header + homeHeader + dialog + settings".
- **E2E (emulator `eink_test`, 1264×1680):** open the Settings tab → the default master-detail settings
  screen appears **unchanged** (sidebar on the left with section icons, content on the right, accent bar on the
  active section). Switch a section, verify that content renders. Behavior-/pixel-identical to before.

## 6. Acceptance

- `SettingsScreen` renders via `LocalResolvedSlots.current.settings(...)`; **both** call sites
  (HomeScreen tab + SettingsRoute) unchanged, `modifier` still respected.
- `UiSlotPack`/`ResolvedSlots`/`DefaultSlots`/`UiSlots.resolve` carry the `settings` region additively;
  header/homeHeader/dialog untouched.
- `DefaultSettings` behavior-/pixel-identical (shown via E2E). `SettingsSections.kt` unchanged. Pure
  fallback tests green. Swap preview compiles.
- `architecture-seams.md` (UI slot seam: "four regions built") + `big-picture-and-goals.md` roadmap
  updated in the same commit (docs-match-code). Memory roadmap pointer updated.

## 7. Not in R2 (YAGNI)

No user settings override, no `ui-api` module, no touch of overlay/tiles/nav slots, no
change to the section **contents** (`SettingsContent.kt`, `ColorFilterSettingsContent.kt`,
`PluginConfigForm.kt`) or to `SettingsSections.kt`/`SettingsViewModel`. Only the settings skeleton
behind the `settings` region. The shared settings rows (`SettingsRow`/`SwitchRow`/… in
`EinkComponents.kt`) stay untouched.

## References

Roadmap `2026-06-12-complete-ui-modularity-roadmap.md` · `architecture-seams.md` (UI slot seam) ·
`komga-plugins` skill (capability recipe pillar 3) · model builds R1 `dialog`
(`2026-06-12-region-slot-dialog.md`, commit ad8f0cc) + `homeHeader` (`2026-06-12-modular-home-header`).
