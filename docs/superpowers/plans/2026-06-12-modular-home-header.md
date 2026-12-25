# Modular Home header + plugin-domain Skill — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the whole home header a swappable `HomeHeaderSlot` via a **capability surface** (`HomeHeaderState`) — the pack arranges, the core owns the logic ("new UI, same core logic") — and capture the principle beforehand in a `plugin-domain` skill.

**Architecture:** Order: (A) write the `plugin-domain` skill (philosophy + plugin construction + pluggable-subsystem recipe), (B) build the header — `HomeHeaderState`/`HomeHeaderSlot` in the existing `UiSlots` seam, `DefaultHomeHeader` as today's layout, `HomeScreen` builds the surface per tab; plugins filter chip→icon (DRY with library, shared `FilterRow` + `PluginFilterMenu`), (C) validation loop `skill-writer`. E-Ink invariants stay host-enforced.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, JUnit (pure `resolve` test), emulator E2E (`eink_test`).

**Spec:** `docs/superpowers/specs/2026-06-12-modular-home-header-plugin-domain-design.md`

---

## File structure

**New:**
- `.claude/skills/plugin-domain/SKILL.md` — plugin philosophy + construction + pluggable-subsystem recipe
- `app/src/main/kotlin/com/komgareader/app/ui/home/HomeHeader.kt` — `HomeHeaderState`/`HomeHeaderSearch`/`HomeHeaderFilter` + `DefaultHomeHeader`
- `app/src/main/kotlin/com/komgareader/app/ui/components/PluginFilterMenu.kt` — plugins type filter menu (single choice)
- `app/src/debug/kotlin/com/komgareader/app/ui/home/HomeHeaderSlotPreview.kt` — swap proof (`@Preview`, debug-only)

**Changed:**
- `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt` — second region `homeHeader`
- `app/src/test/kotlin/com/komgareader/app/ui/slots/SlotFallbackTest.kt` — `homeHeader` fallback
- `app/src/main/kotlin/com/komgareader/app/ui/components/AnchoredMenuPopup.kt` — shared `FilterRow`
- `app/src/main/kotlin/com/komgareader/app/ui/components/TypeFilterMenu.kt` — uses shared `FilterRow`
- `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt` — builds `HomeHeaderState`, calls slot; plugins chip→icon; `PluginFilterChip` removed
- `.claude/rules/architecture-seams.md`, `.claude/rules/big-picture-and-goals.md` — docs-match-code

---

## Phase 0 — `plugin-domain` skill (deliverable A, first)

### Task 1: Write the `plugin-domain` skill

**Files:**
- Create: `.claude/skills/plugin-domain/SKILL.md`

Follow the `writing-skills` discipline (clear `name`/`description` frontmatter, triggers in the `description`,
concise, references instead of duplicating). In English, `[[wikilink]]` references, target/actual separated.

- [ ] **Step 1: Write SKILL.md** — with this structure and content (no code, pure docs):

Frontmatter:
```markdown
---
name: plugin-domain
description: Use when building or extending plugins (source/preset/UI), designing the plugin/UI-pack ABI, or making ANY subsystem pluggable in the Komga-Reader. Bundles the plugin philosophy, how a plugin is built, and the recipe for a new pluggable subsystem (capability surface, "new UI, same core logic").
---
```

Three pillars (sections):
1. **Plugin philosophy** — core stays / chrome + capabilities swappable; variability behind seams;
   **declarative instead of arbitrary Compose code** (pack/plugin provides a *description*, host renders +
   enforces E-Ink invariants); ABI gate = two ints (additive, new capability = new optional
   interface); the three plugin types + order (preset → source → UI/capability, last/riskiest);
   TOFU signature pinning; `plugin-sdk` as the only `compileOnly` artifact; **"new UI, same core logic"**
   (pack arranges capabilities, never re-implements them).
2. **How a plugin is built** — `plugin-sdk` `compileOnly`, manifest metadata, discovery via
   `PluginHost`, signature/fingerprint, repo index. References: Kavita source + color preset plugin.
3. **Recipe: making a new subsystem pluggable** (5 steps): (1) define the capability contract
   (named set of data+callbacks, no arbitrary code); (2) host owns the logic (build the surface);
   (3) in-tree slot with default (missing → default, never null, analogous to `StubSource`); (4) cut ABI-compatible
   (E-Ink invariants host-enforced, never pack); (5) pack/plugin arranges/delivers, never implements the logic.

References below: `[[project-komga-eink-reader]]`, rules `architecture-seams.md`, `source-extensibility.md`,
`source-agnostic-integration.md`, `big-picture-and-goals.md`, `shared-structure-before-variants.md`.
Placeholder `[[modular-home-header]]` as a future reference example (really linked in Phase 5).

- [ ] **Step 2: Check against the `writing-skills` checklist** — `description` starts with "Use when…",
  contains triggers; skill is self-contained; no phantom types (every mentioned type exists in code:
  verify `PluginHost`/`plugin-sdk`/`SourcePlugin`/`ColorPresetSpec` via `grep`).

Run: `grep -rn "class PluginHost\\|SourcePlugin\\|ColorPresetSpec" plugin-host plugin-api source-api 2>/dev/null | head`
Expected: hits for all mentioned types (otherwise correct the names in the skill).

- [ ] **Step 3: Commit**

```bash
git add .claude/skills/plugin-domain/SKILL.md
git commit -m "docs(skill): plugin-domain — plugin philosophy + pluggable-subsystem recipe"
```

---

## Phase 1 — Capability surface + slot contract

### Task 2: `HomeHeaderState` + `DefaultHomeHeader` (capability surface)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeHeader.kt`

The surface is host-built; `DefaultHomeHeader` renders it in today's Onyx layout (behavior-identical
to the current inline `TopAppBar` block). Take the current block from `HomeScreen.kt` (lines ~140–283) as
a template, but data-driven from `HomeHeaderState`.

- [ ] **Step 1: Write `HomeHeader.kt`**

```kotlin
package com.komgareader.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.komgareader.app.ui.components.EinkSearchBar

/**
 * The **capability surface** of the home header: a named set of capabilities + callbacks that the
 * host (core) builds and a [com.komgareader.app.ui.slots.HomeHeaderSlot] (pack) **arranges** — never
 * re-implements ("new UI, same core logic"). Cut ABI-compatible; E-Ink invariants stay
 * host-enforced (`LocalDisplayBehavior`/`LocalDesignTokens`), are NOT part of the surface.
 */
data class HomeHeaderState(
    val status: @Composable () -> Unit,
    val search: HomeHeaderSearch,
    val filter: HomeHeaderFilter?,
    val menu: @Composable () -> Unit,
    val actions: @Composable RowScope.() -> Unit,
)

/** Search capability: text + callbacks + optional `leading` content (e.g. library filter chips). */
data class HomeHeaderSearch(
    val query: String,
    val onQueryChange: (String) -> Unit,
    val onSubmit: () -> Unit,
    val placeholder: String,
    val actionLabel: String,
    val clearLabel: String?,
    val onClear: (() -> Unit)?,
    val leading: (@Composable RowScope.() -> Unit)?,
)

/** Generic filter icon slot — library AND plugins share it (DRY). The host provides the
 *  accompanying menu via [HomeHeaderState.menu]; here only icon + anchor + click. */
data class HomeHeaderFilter(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
    val onAnchor: (IntOffset) -> Unit,
)

/**
 * The bundled default layout (Onyx look): status cluster left · centered search (max 408dp) ·
 * 40dp filter icon slot · right actions · menu overlay. Behavior-identical to the previous
 * inline `TopAppBar` block in HomeScreen.
 */
@Composable
fun DefaultHomeHeader(state: HomeHeaderState) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart)) { state.status() }
        Row(
            Modifier.align(Alignment.Center).fillMaxWidth(0.62f).widthIn(max = 408.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EinkSearchBar(
                query = state.search.query,
                onQueryChange = state.search.onQueryChange,
                onSubmit = state.search.onSubmit,
                placeholder = state.search.placeholder,
                actionLabel = state.search.actionLabel,
                clearLabel = state.search.clearLabel,
                onClear = state.search.onClear,
                leading = state.search.leading,
                modifier = Modifier.weight(1f),
            )
            // Filter slot: fixed width on ALL tabs (search field equally wide everywhere). Only filled
            // when the tab provides a filter capability.
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                state.filter?.let { f ->
                    IconButton(
                        onClick = f.onClick,
                        modifier = Modifier.onGloballyPositioned { coords ->
                            val pos = coords.positionInWindow()
                            f.onAnchor(
                                IntOffset(
                                    (pos.x + coords.size.width).toInt(),
                                    (pos.y + coords.size.height).toInt(),
                                ),
                            )
                        },
                    ) {
                        Icon(f.icon, contentDescription = f.contentDescription)
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            state.actions()
        }
        state.menu()
    }
}
```

- [ ] **Step 2: Build (still unused)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (unused warnings ok).

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/home/HomeHeader.kt
git commit -m "feat(app): HomeHeaderState (capability surface) + DefaultHomeHeader"
```

### Task 3: Extend `UiSlots` with the `homeHeader` region (test-driven)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/slots/SlotFallbackTest.kt`

- [ ] **Step 1: Add failing test** (append to the existing `SlotFallbackTest` — read the file first, mirror the pattern). If the file does not exist, create it:

```kotlin
package com.komgareader.app.ui.slots

import org.junit.Assert.assertSame
import org.junit.Test

class HomeHeaderSlotFallbackTest {

    private val customHomeHeader: HomeHeaderSlot = { /* no-op pack */ }

    @Test
    fun `resolve falls back to default homeHeader when pack provides none`() {
        val resolved = UiSlots.resolve(UiSlotPack())
        assertSame(DefaultSlots.homeHeader, resolved.homeHeader)
    }

    @Test
    fun `resolve passes through pack homeHeader when provided`() {
        val resolved = UiSlots.resolve(UiSlotPack(homeHeader = customHomeHeader))
        assertSame(customHomeHeader, resolved.homeHeader)
    }
}
```

- [ ] **Step 2: Red** — `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.slots.HomeHeaderSlotFallbackTest"`
  Expected: FAIL (`HomeHeaderSlot`/`homeHeader` unresolved).

- [ ] **Step 3: Extend `UiSlots.kt`** — `HomeHeaderSlot` typealias, `UiSlotPack.homeHeader`,
  `ResolvedSlots.homeHeader`, `UiSlots.resolve`, `DefaultSlots.homeHeader`:

```kotlin
import com.komgareader.app.ui.home.DefaultHomeHeader
import com.komgareader.app.ui.home.HomeHeaderState

/** Contract of the home header region: gets the [HomeHeaderState] capability surface and arranges
 *  it. Wider than [HeaderSlot] (which only does title/onBack/actions), because the home header carries
 *  status + search + filter + tab actions. A pack arranges/restyles, never implements the logic. */
typealias HomeHeaderSlot = @Composable (state: HomeHeaderState) -> Unit
```

`UiSlotPack` → `data class UiSlotPack(val header: HeaderSlot? = null, val homeHeader: HomeHeaderSlot? = null)`.
`ResolvedSlots` → `data class ResolvedSlots(val header: HeaderSlot, val homeHeader: HomeHeaderSlot)`.
`UiSlots.resolve` → `ResolvedSlots(header = pack.header ?: DefaultSlots.header, homeHeader = pack.homeHeader ?: DefaultSlots.homeHeader)`.
`DefaultSlots` → additionally `val homeHeader: HomeHeaderSlot = { state -> DefaultHomeHeader(state) }`.

- [ ] **Step 4: Green** — same test command → PASS (2 tests). Additionally the existing `SlotFallbackTest`
  (header) must stay green: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.slots.*"`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt app/src/test/kotlin/com/komgareader/app/ui/slots/
git commit -m "feat(app): UiSlots second region homeHeader (fallback-tested)"
```

---

## Phase 2 — Shared `FilterRow` + `PluginFilterMenu` (DRY)

### Task 4: Extract `FilterRow` + `PluginFilterMenu`

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/AnchoredMenuPopup.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/TypeFilterMenu.kt`
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/PluginFilterMenu.kt`

`FilterRow` is today **private** in `TypeFilterMenu.kt` (label left + checkmark right). Plugins needs
the same row → lift it into `AnchoredMenuPopup.kt` as a **public** `FilterRow`, both menus use it.

- [ ] **Step 1: Lift `FilterRow` into `AnchoredMenuPopup.kt`** — verbatim from `TypeFilterMenu.kt`
  (the private `FilterRow`), but `public`, in package `com.komgareader.app.ui.components`:

```kotlin
/** One filter menu row: label left + checkmark right when active (E-Ink calm, no radio).
 *  Shared by [TypeFilterMenu] and [PluginFilterMenu]. */
@Composable
fun FilterRow(label: String, checked: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (checked) {
            Icon(
                AppIcons.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
```
Add necessary imports in `AnchoredMenuPopup.kt` (`clickable`, `fillMaxWidth`, `padding`, `size`, `Row`,
`Text`, `Icon`, `MaterialTheme`, `Alignment`, `AppIcons`).

- [ ] **Step 2: REMOVE the private `FilterRow` from `TypeFilterMenu.kt`** (now uses the shared one —
  same package, no import needed). Verify `TypeFilterMenu` still compiles.

- [ ] **Step 3: Write `PluginFilterMenu.kt`** (single choice, checkmark on active):

```kotlin
package com.komgareader.app.ui.components

import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.data.plugin.repo.PluginTypeFilter

/**
 * Filter menu of the plugins tab: single choice All/Sources/Presets (checkmark on active). Mirrors
 * [TypeFilterMenu] (shared [FilterRow] + [AnchoredMenuPopup]); opens under the filter icon.
 * Selection closes the menu (single choice, no multi-toggle).
 */
@Composable
fun PluginFilterMenu(
    anchor: IntOffset,
    selected: PluginTypeFilter,
    onSelect: (PluginTypeFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AnchoredMenuPopup(anchor = anchor, alignEnd = true, onDismiss = onDismiss) {
        FilterRow(label = s.pluginFilterAll, checked = selected == PluginTypeFilter.ALL) {
            onSelect(PluginTypeFilter.ALL); onDismiss()
        }
        HorizontalDivider()
        FilterRow(label = s.pluginFilterSources, checked = selected == PluginTypeFilter.SOURCES) {
            onSelect(PluginTypeFilter.SOURCES); onDismiss()
        }
        HorizontalDivider()
        FilterRow(label = s.pluginFilterPresets, checked = selected == PluginTypeFilter.PRESETS) {
            onSelect(PluginTypeFilter.PRESETS); onDismiss()
        }
    }
}
```

- [ ] **Step 4: Build**

Run: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, existing tests green.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/AnchoredMenuPopup.kt app/src/main/kotlin/com/komgareader/app/ui/components/TypeFilterMenu.kt app/src/main/kotlin/com/komgareader/app/ui/components/PluginFilterMenu.kt
git commit -m "refactor(app): shared FilterRow + PluginFilterMenu (single choice)"
```

---

## Phase 3 — Wire `HomeScreen` to the slot + plugins filter icon

### Task 5: `HomeScreen` builds `HomeHeaderState`, calls the slot; plugins chip → icon+menu

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt`

The inline `TopAppBar` block (lines ~138–285) gets replaced: build one `HomeHeaderState` per tab and
render `LocalResolvedSlots.current.homeHeader(state)`. The plugins `PluginFilterChip` is dropped in favor
of a `HomeHeaderFilter` + `PluginFilterMenu`.

- [ ] **Step 1: New states for the plugins filter menu** (with the other filter states, ~lines 93–94):

```kotlin
    var pluginFilterMenuOpen by remember { mutableStateOf(false) }
    var pluginFilterAnchor by remember { mutableStateOf(IntOffset.Zero) }
```

- [ ] **Step 2: Replace the `topBar` lambda** — replace the whole `if (!collectionDetailOpen) TopAppBar(...)` block
  (lines 138–285) with a slot call with the built surface:

```kotlin
        topBar = {
            val collectionDetailOpen = selected == TAB_COLLECTIONS && openCollectionId != null
            if (!collectionDetailOpen) {
                val state = HomeHeaderState(
                    status = { StatusCluster() },
                    search = HomeHeaderSearch(
                        query = query,
                        onQueryChange = {
                            query = it
                            if (selected == TAB_PLUGINS) pluginsVm.setQuery(it)
                        },
                        onSubmit = { submitSearch() },
                        placeholder = if (onSettingsTab) s.searchSettingsHint
                            else if (selected == TAB_PLUGINS) s.pluginSearchHint
                            else s.searchMediaHint,
                        actionLabel = s.searchAction,
                        clearLabel = s.clearSearch,
                        onClear = {
                            query = ""
                            submitted = ""
                            if (selected == TAB_PLUGINS) pluginsVm.setQuery("")
                        },
                        leading = if (selected == TAB_LIBRARY && (typeFilter.value.isNotEmpty() || downloadedOnly)) {
                            {
                                typeFilter.value.forEach { type ->
                                    TypeFilterChip(
                                        label = s.localizedContentType(type),
                                        onRemove = { typeFilter.value = typeFilter.value - type },
                                    )
                                }
                                if (downloadedOnly) {
                                    TypeFilterChip(label = s.filterDownloaded, onRemove = { downloadedOnly = false })
                                }
                            }
                        } else null,
                    ),
                    filter = when (selected) {
                        TAB_LIBRARY -> HomeHeaderFilter(
                            icon = AppIcons.Filter,
                            contentDescription = s.filterByType,
                            onClick = { filterMenuOpen = true },
                            onAnchor = { filterAnchor = it },
                        )
                        TAB_PLUGINS -> HomeHeaderFilter(
                            icon = AppIcons.Filter,
                            contentDescription = s.filterByType,
                            onClick = { pluginFilterMenuOpen = true },
                            onAnchor = { pluginFilterAnchor = it },
                        )
                        else -> null
                    },
                    menu = {
                        if (filterMenuOpen && selected == TAB_LIBRARY) {
                            TypeFilterMenu(
                                anchor = filterAnchor,
                                selected = typeFilter.value,
                                onToggle = { type ->
                                    typeFilter.value =
                                        if (type in typeFilter.value) typeFilter.value - type
                                        else typeFilter.value + type
                                },
                                downloadedSelected = downloadedOnly,
                                onToggleDownloaded = { downloadedOnly = !downloadedOnly },
                                onDismiss = { filterMenuOpen = false },
                            )
                        }
                        if (pluginFilterMenuOpen && selected == TAB_PLUGINS) {
                            PluginFilterMenu(
                                anchor = pluginFilterAnchor,
                                selected = pluginTypeFilter,
                                onSelect = { pluginsVm.setTypeFilter(it) },
                                onDismiss = { pluginFilterMenuOpen = false },
                            )
                        }
                    },
                    actions = {
                        when (selected) {
                            TAB_LIBRARY -> IconButton(onClick = { libraryVm.refresh() }) {
                                Icon(AppIcons.Refresh, contentDescription = null)
                            }
                            TAB_PLUGINS -> {
                                IconButton(onClick = { showRepoMgmt = true }) {
                                    Icon(AppIcons.Settings, contentDescription = s.repoBrowserManage)
                                }
                                IconButton(onClick = { pluginsVm.reload() }) {
                                    Icon(AppIcons.Refresh, contentDescription = s.repoBrowserRefresh)
                                }
                            }
                            TAB_COLLECTIONS -> if (openCollectionId == null) {
                                IconButton(onClick = { showCreateCollection = true }) {
                                    Icon(AppIcons.Plus, contentDescription = s.newCollection)
                                }
                                RotatingViewModeButton(
                                    current = collectionsViewMode,
                                    onSelect = { collectionsVm.setViewMode(it.name) },
                                    listLabel = s.viewList,
                                    tileLabel = s.viewTile,
                                    largeTileLabel = s.viewLargeTile,
                                )
                                IconButton(onClick = { collectionsVm.syncNow() }) {
                                    Icon(AppIcons.Refresh, contentDescription = s.collectionSyncNow)
                                }
                            }
                            TAB_GROUPS -> {
                                IconButton(onClick = { showCreateGroup = true }) {
                                    Icon(AppIcons.Plus, contentDescription = s.newGroup)
                                }
                                RotatingViewModeButton(
                                    current = groupsViewMode,
                                    onSelect = { groupsVm.setViewMode(it.name) },
                                    listLabel = s.viewList,
                                    tileLabel = s.viewTile,
                                    largeTileLabel = s.viewLargeTile,
                                )
                            }
                        }
                    },
                )
                LocalResolvedSlots.current.homeHeader(state)
            }
        },
```

- [ ] **Step 3: Delete `PluginFilterChip`** (the private composable, ~lines 364–384) — no longer used.

- [ ] **Step 4: Add `pluginFilterMenuOpen` to the `onSelect` reset** of the `EinkBottomBar`
  (at `showRepoMgmt = false`): `pluginFilterMenuOpen = false`.

- [ ] **Step 5: Imports** — add: `com.komgareader.app.ui.slots.LocalResolvedSlots`,
  `com.komgareader.app.ui.components.PluginFilterMenu`. Check whether the `TopAppBar` import is now unused
  (the slot no longer renders a `TopAppBar` directly in HomeScreen — `DefaultHomeHeader` also uses no
  `TopAppBar`, but a `Box`): if unused, remove it. `StatusCluster`, `EinkSearchBar`,
  `IntOffset` stay used.

> **Important on `TopAppBar`:** The previous layout was inside `TopAppBar(title = { Box {...} })`.
> `DefaultHomeHeader` renders the `Box` **without** a `TopAppBar` wrapper. That is intended (the slot
> provides the header content; the `Scaffold` gives it the top area). Verify in E2E that
> height/padding are right — if the header sits too tight at the top, wrap the `Box` in `DefaultHomeHeader`
> in a `TopAppBar(title = { … })` (then move the `TopAppBar` import there) or add a top padding.

- [ ] **Step 6: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt
git commit -m "feat(app): HomeScreen renders HomeHeaderSlot; plugins filter chip->icon+menu"
```

---

## Phase 4 — Swap proof + docs-match-code

### Task 6: `@Preview` swap proof + pull rules along

**Files:**
- Create: `app/src/debug/kotlin/com/komgareader/app/ui/home/HomeHeaderSlotPreview.kt`
- Modify: `.claude/rules/architecture-seams.md`, `.claude/rules/big-picture-and-goals.md`

- [ ] **Step 1: Swap proof preview** (debug-only, NO user setting) — an alternative layout
  that arranges the same `HomeHeaderState` differently (proof: whole layout replaceable via pack):

```kotlin
package com.komgareader.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * Swap proof: an alternative home header layout (status on top, search+actions below) that
 * arranges the same [HomeHeaderState] surface differently — without touching tab logic. Proves that a
 * UI pack can replace the whole header. DEBUG/Preview ONLY, no user setting.
 */
@Composable
fun AlternativeHomeHeader(state: HomeHeaderState) {
    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        state.status()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            state.actions()
        }
        state.menu()
    }
}

@Preview(widthDp = 1264, heightDp = 200)
@Composable
private fun AlternativeHomeHeaderPreview() {
    AlternativeHomeHeader(
        HomeHeaderState(
            status = {},
            search = HomeHeaderSearch("", {}, {}, "Search", "", null, null, null),
            filter = null,
            menu = {},
            actions = {},
        ),
    )
}
```

- [ ] **Step 2: Pull along `architecture-seams.md`** — the "UI slot seam / chrome" section: add the second
  region `homeHeader` as actual (capability surface `HomeHeaderState`, `HomeHeaderSlot`,
  `DefaultHomeHeader`); mark the previous "exception HomeScreen" as **lifted**.

- [ ] **Step 3: Pull along `big-picture-and-goals.md`** — in the ui-modularity `docs-match-code` paragraph:
  the HomeScreen header is now swappable via `LocalResolvedSlots.current.homeHeader` (second built
  region after `header`); note the capability-surface principle ("new UI, same core logic"). Correct the
  "exception HomeScreen does not fit HeaderSlot v1" passage accordingly.

- [ ] **Step 4: Build (preview compiles in debug)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/debug/kotlin/com/komgareader/app/ui/home/HomeHeaderSlotPreview.kt .claude/rules/architecture-seams.md .claude/rules/big-picture-and-goals.md
git commit -m "docs+feat(app): home header swap proof + UI slot seam homeHeader (docs-match-code)"
```

### Task 7: E2E on `eink_test`

**Precondition:** emulator `eink_test` (1264×1680@300) is running.

- [ ] **Step 1: Install** — `./gradlew :app:installDebug`

- [ ] **Step 2: Verify visually/screenshot:**
  1. All 5 tabs: header renders (StatusCluster left, search centered, tab actions right) — no
     layout break vs. before.
  2. Library: filter icon right of search → menu (type + downloaded) → filter works; active
     filter chips in the search field.
  3. Plugins: **filter icon** right of search (no longer a chip) → `PluginFilterMenu` (All/Sources/
     Presets, checkmark on active) → selection filters the list + closes the menu.
  4. Plugins: search, ⚙ repo settings, ⟳ reload still functional.
  5. Tab switch clears search/filter state (no leak).

- [ ] **Step 3: Full test**

Run: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all unit tests green.

- [ ] **Step 4: Commit (if E2E adjustments)** — otherwise skip.

---

## Phase 5 — Validation loop (skill ↔ header)

### Task 8: `skill-writer` validates header against `plugin-domain` skill, align both

**Files:**
- Modify: `.claude/skills/plugin-domain/SKILL.md` (additions from validation)
- If needed modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeHeader.kt` etc. (header improvements)

- [ ] **Step 1: Apply `writing-skills` (skill-writer)** — check the built header against the
  `plugin-domain` skill: Does `HomeHeaderState` follow the capability-surface recipe (named capabilities,
  no logic in the slot)? Is "new UI, same core logic" upheld (the `HomeHeaderSlot` only arranges,
  never implements search/sync/filter)? Are E-Ink invariants host-enforced? Note gaps.

- [ ] **Step 2: Extend the skill** — add missing principles/anti-patterns the header revealed to the
  skill (e.g. "menu overlay belongs in the surface, not in the slot", "filter mechanics once in the
  default, not per tab"). Link the header as a real reference example: create `[[modular-home-header]]`
  in `MEMORY.md`/a memo OR reference `app/ui/home/HomeHeader.kt` directly in the skill (no phantom link).

- [ ] **Step 3: Improve the header** — if validation found a deviation (e.g. a capability still
  carrying logic in the slot), adjust the header so it follows the skill. Keep build + tests green.

- [ ] **Step 4: Build + commit**

```bash
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest
git add .claude/skills/plugin-domain/SKILL.md app/src/main/kotlin/com/komgareader/app/ui/home/
git commit -m "docs+refactor: plugin-domain skill and header aligned (validation loop)"
```

---

## Self-review notes (checked before handoff)

- **Spec coverage:** A skill (Task 1) · B capability surface (Task 2) + slot (Task 3) + plugins filter
  DRY (Task 4) + HomeScreen wiring/chip→icon (Task 5) + swap proof/docs (Task 6) + E2E (Task 7) ·
  C validation loop (Task 8). Complete.
- **Type consistency:** `HomeHeaderState`/`HomeHeaderSearch`/`HomeHeaderFilter` used identically throughout;
  `HomeHeaderSlot` = `@Composable (HomeHeaderState) -> Unit`; `DefaultSlots.homeHeader` ↔
  `ResolvedSlots.homeHeader` ↔ `UiSlotPack.homeHeader`; `FilterRow`/`PluginFilterMenu`/`PluginTypeFilter`
  match between Task 4 and Task 5.
- **Open verifications at build time:** `SlotFallbackTest` file name/package before appending (Task 3);
  `TopAppBar` wrapper height in E2E (Task 5 Step 5 note); `AnchoredMenuPopup.kt` imports (Task 4).
