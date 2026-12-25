# Modular home header + plugin-domain skill

**Date:** 2026-06-12
**Status:** Design (approved, before implementation plan)

## Guiding idea: "new UI, same core logic"

Modular UI means: the **whole** header (and prospectively the whole chrome) is reorderable/replaceable by the
community — **but all capabilities the header offers** (library search,
plugin search + sync, filter options, refresh, "new" actions) stay **core-owned**. A
UI pack *arranges, restyles and hides* these capabilities, it **never re-implements** them. The
core logic (search, sync, filter) lives exactly once in the core; only the presentation is pluggable.

Concretely: the host builds a **capability surface** (`HomeHeaderState`) — a named set of
capabilities + callbacks. The `HomeHeaderSlot` (pack) receives this surface and arranges it. When the
UI-pack **ABI** (phase-4 should) is built, **this capability set** is what gets registered there. In-tree today, but designed ABI-capable.

This principle is not header-specific — it is the general recipe for making a subsystem pluggable. Therefore it
first goes into a **`plugin-domain` skill**, and the header is its first showcase example.

## Order (iterative, skill as spec)

1. **Write the `plugin-domain` skill** — philosophy + plugin building + pluggable-subsystem recipe.
2. **Build the header** strictly according to the skill (capability surface + `HomeHeaderSlot`).
3. **Validation loop with `skill-writer`** — check whether the header follows the skill; iteratively align skill **and**
   header until both match. The skill is the spec, the header its proof.

---

## Deliverable A — `plugin-domain` skill

**Location:** `.claude/skills/plugin-domain/SKILL.md` (+ sub-skills if needed). Entry/index skill for
every piece of work on plugins **and** on pluggable subsystems.

**Content (three pillars):**

1. **Plugin philosophy** (condensed from the existing rules, not duplicated — reference them):
   - Core stays · chrome + capabilities replaceable (the dividing line from `big-picture-and-goals.md`).
   - Variability behind seams (`architecture-seams.md`), shared structure before the n-th variant
     (`shared-structure-before-variants.md`).
   - **Declarative, not arbitrary Compose code** — pack/plugin delivers a *description*, the host
     renders it + enforces E-Ink invariants.
   - ABI gate as two ints; new capability = new optional interface (additive, no bump).
   - The three plugin types + order: colour preset (data-only) → source → UI/capability (last,
     risky).
   - TOFU signature pinning, `plugin-sdk` as the only `compileOnly` artifact.
   - **"New UI, same core logic"**: pack arranges capabilities, never re-implements them.

2. **How a plugin is built:** link `plugin-sdk` `compileOnly`, manifest metadata
   (`ENTRY_CLASS`/`ABI_VERSION`/asset names), discovery via `PluginHost`, signature/fingerprint,
   repo index entry. Reference the Kavita plugin + colour-preset plugin as references.

3. **Recipe: making a new subsystem pluggable** (the general core):
   1. **Define the capability contract** — which capabilities does the subsystem expose? As a named,
      stable set (data + callbacks), not as arbitrary code.
   2. **Host owns the logic** — the capability lives once in the core; the host builds the surface.
   3. **Seam/slot with default** — in-tree slot (like `UiSlots`), default pack = shipped behavior,
      missing slot → default (never null, analogous to `StubSource`).
   4. **Design ABI-capable** — the capability set is cut so it can later be frozen into the UI-pack ABI;
      E-Ink invariants stay **host-enforced**, never from the pack.
   5. **Pack/plugin arranges/supplies** — the external side arranges/restyles, never implements the logic.

**Style:** like the existing skills/rules (English, `[[wikilink]]` references,
should/actual separated, docs-match-code). No phantom type that `grep` cannot find.

---

## Deliverable B — Modular home header (first example of the recipe)

### B.1 Capability surface `HomeHeaderState`

Host-built holder (new file `app/ui/home/HomeHeader.kt`), named capabilities:

```kotlin
/** The capability surface of the home header: capabilities + callbacks provided by the core
 *  and arranged by a HomeHeaderSlot (pack) — never re-implemented. Cut ABI-capable. */
data class HomeHeaderState(
    val status: @Composable () -> Unit,                       // Default: StatusCluster
    val search: HomeHeaderSearch,
    val filter: HomeHeaderFilter?,                            // null = no filter on this tab
    val menu: @Composable () -> Unit,                         // open filter popup (anchored) or {}
    val actions: @Composable RowScope.() -> Unit,            // tab-specific right-side actions
)

data class HomeHeaderSearch(
    val query: String,
    val onQueryChange: (String) -> Unit,
    val onSubmit: () -> Unit,
    val placeholder: String,
    val clearLabel: String?,
    val onClear: (() -> Unit)?,
    val leading: (@Composable RowScope.() -> Unit)?,        // library filter chips etc.
)

/** Generic filter-icon slot — library AND plugins share it (DRY). */
data class HomeHeaderFilter(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
    val onAnchor: (IntOffset) -> Unit,                       // onGloballyPositioned → anchor
)
```

E-Ink invariants are **not** part of the surface — they stay host-enforced via
`LocalDisplayBehavior`/`LocalDesignTokens`/`LocalEinkMode`. A pack supplies only structure/arrangement.

### B.2 `HomeHeaderSlot` in the `UiSlots` seam (second region after `header`)

In `app/ui/slots/UiSlots.kt`, analogous to the existing `header`:

```kotlin
typealias HomeHeaderSlot = @Composable (state: HomeHeaderState) -> Unit

data class UiSlotPack(
    val header: HeaderSlot? = null,
    val homeHeader: HomeHeaderSlot? = null,                  // NEW
)
data class ResolvedSlots(
    val header: HeaderSlot,
    val homeHeader: HomeHeaderSlot,                          // NEW, guaranteed non-null
)
object UiSlots {
    fun resolve(pack: UiSlotPack) = ResolvedSlots(
        header = pack.header ?: DefaultSlots.header,
        homeHeader = pack.homeHeader ?: DefaultSlots.homeHeader,   // NEW
    )
}
object DefaultSlots {
    val homeHeader: HomeHeaderSlot = { state -> DefaultHomeHeader(state) }   // NEW
}
```

### B.3 `DefaultHomeHeader` (today's layout extracted)

`app/ui/home/HomeHeader.kt`: renders the surface in today's Onyx layout — StatusCluster left ·
centered `EinkSearchBar` (with `search.leading`) · 40dp filter-icon slot (filled when
`state.filter != null`) · `state.actions` right · `state.menu()`. Behavior identical to today's
direct `TopAppBar` call (no visual difference for the default pack).

### B.4 `HomeScreen` shrinks

`HomeScreen` builds a `HomeHeaderState` per tab from its states/VMs and calls
`LocalResolvedSlots.current.homeHeader(state)` in the `Scaffold(topBar = …)`. The 282-line function
loses the inline TopAppBar block; the tab logic (which actions, which filter) stays in the host.

### B.5 Plugins filter → icon (DRY with library) — the small addition alongside the refactor

The rotating `PluginFilterChip` is **dropped**. The shared 40dp filter-icon slot (today only
library) becomes **generic** via `HomeHeaderFilter` — **library and plugins share icon + anchor +
popup mechanics**. For TAB_PLUGINS the host supplies a `HomeHeaderFilter` (icon `AppIcons.Filter`)
and as `menu` a **new `PluginFilterMenu`** (single-select All/Sources/Presets, **checkmark on
active**) in the `AnchoredMenuPopup`, **analogous to `TypeFilterMenu`**. Library keeps supplying its
`TypeFilterMenu`. Thus the filter-icon mechanics exist exactly **once** in the `DefaultHomeHeader`, not
duplicated per tab.

### B.6 Swap proof & tests

- **Swap proof:** `@Preview` (debug-only) with an alternative `HomeHeaderSlot` (e.g. search on top,
  actions below) — shows that the whole layout is replaceable via a pack without touching tab logic.
  **No** user setting (pack loader stays a phase-4 should).
- **Unit test:** `UiSlots.resolve` — `homeHeader` falls back to `DefaultSlots.homeHeader` when the pack
  supplies none (never null), and passes through when present.
- **E2E (`eink_test` 1264×1680@300):** library filter unchanged (icon → menu → filter works);
  plugins filter now **icon + menu** instead of chip (All/Sources/Presets, checkmark); header renders correctly on
  all 5 tabs (status/search/actions/menus); plugins search + reload + repo settings
  still functional.

---

## Deliverable C — Validation loop (skill ↔ header)

After the header build: `skill-writer` (writing-skills) checks the header against the `plugin-domain` skill —
does the capability surface follow the recipe? Is "new UI, same core logic" upheld (no logic in the
slot)? Gaps → **extend the skill** (example/anti-pattern) **and** **improve the header**, until both
are congruent. The header becomes the referenced example in the skill (`[[modular-home-header]]`).

---

## Module boundaries / invariants (non-negotiable)

- **E-Ink host-enforced:** motion via `allowsMotion`, accent via `allowsAccentColor` — never in the slot.
- **Source-agnostic:** the header knows no concrete source; the plugin filter operates via
  `PluginTypeFilter` (data), not via plugin-host types in the UI.
- **Default never null:** missing slot → `DefaultSlots` (analogous to `StubSource`).
- **docs-match-code:** update `architecture-seams.md` (UI slot seam: second region `homeHeader`) +
  `big-picture-and-goals.md` (HomeScreen exception lifted) in the same commit.

## Non-goals (YAGNI)

- **No** external UI-pack loader / no own `ui-api` module / no ABI freeze (all phase-4 should).
  The slot contract deliberately stays in-tree, additively extensible.
- **None** of the other chrome regions (overlay/tiles/nav/settings/dialog) — only `homeHeader`.
- **No** rework of the tab logic / view models beyond what is needed.

## Affected/new files (guideline)

**New:** `.claude/skills/plugin-domain/SKILL.md`; `app/ui/home/HomeHeader.kt` (`HomeHeaderState`,
`HomeHeaderSearch`, `HomeHeaderFilter`, `DefaultHomeHeader`); `app/ui/components/PluginFilterMenu.kt`;
tests (`UiSlots.resolve` extension).
**Changed:** `app/ui/slots/UiSlots.kt` (homeHeader region); `app/ui/home/HomeScreen.kt` (builds surface,
calls slot, plugins chip → filter out); `.claude/rules/architecture-seams.md`,
`.claude/rules/big-picture-and-goals.md` (docs-match-code).

## References

`big-picture-and-goals.md` (ui-modularity, plugins, device classes), `architecture-seams.md`
(UI slot seam), `source-extensibility.md` + `source-agnostic-integration.md` (seam-A recipe as
model for the capability recipe), `shared-structure-before-variants.md` (DRY of the filter mechanics).
Belongs to [[project-komga-eink-reader]].
