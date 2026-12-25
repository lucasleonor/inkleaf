# Modular UI: shell pack — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Put the whole home layout skeleton behind a capability surface (`AppShellState`), so a second shell pack (phone, drawer/rail) can arrange the same functionality fundamentally differently — form-factor-driven, without core rework.

**Architecture:** Core (`HomeShellHost`) builds `AppShellState` from named pieces (nav as data, content/header as host-built composables). A `ShellPack` (`@Composable (AppShellState) -> Unit`) arranges it; `DefaultShell` = today's bottom bar (pixel-identical), `PhoneShell` = drawer (swap proof). Selection via `formFactorFor(screenWidthDp)` over `ShellPackRegistry`, orthogonal to the device class (theme). NavHost/reader stay untouched (sibling routes).

**Tech Stack:** Kotlin, Jetpack Compose, Material3, JUnit5 (pure tests), Hilt VMs (existing), emulator `eink_test`.

**Spec:** `docs/superpowers/specs/2026-06-12-modular-ui-shell-pack-design.md`

---

## File structure

- Create `app/src/main/kotlin/com/komgareader/app/ui/shell/AppShellState.kt` — capability surface (`AppShellState`, `ShellDestination`, `ShellDestinationId`).
- Create `app/src/main/kotlin/com/komgareader/app/ui/shell/ShellPack.kt` — `ShellPack` fun-interface, `ShellFormFactor`, pure `formFactorFor`, `ShellPackRegistry`.
- Create `app/src/main/kotlin/com/komgareader/app/ui/shell/DefaultShell.kt` — today's bottom-bar arrangement (extracted from `HomeScreen`).
- Create `app/src/main/kotlin/com/komgareader/app/ui/shell/PhoneShell.kt` — drawer/rail arrangement (phase C).
- Modify `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt` — becomes `HomeShellHost`: builds `AppShellState`, resolves the pack, renders it. No more arrangement logic.
- Test `app/src/test/kotlin/com/komgareader/app/ui/shell/ShellSelectionTest.kt` — `formFactorFor` + `ShellPackRegistry` resolution (pure).
- Modify `.claude/rules/architecture-seams.md` — bring the shell-pack region up to actual state (phase D).
- Rename `.claude/skills/plugin-domain/` → `.claude/skills/komga-plugins/` + content (phase D).

---

## Phase A — capability surface + default shell (behavior-preserving)

### Task A1: Create the surface types

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/shell/AppShellState.kt`

- [ ] **Step 1: Write the types**

```kotlin
package com.komgareader.app.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.komgareader.app.ui.home.HomeHeaderState

/** Stable, device-independent identity of a home destination. The order in [AppShellState.destinations]
 *  determines the display order; a pack arranges them but never changes the set. */
enum class ShellDestinationId { LIBRARY, COLLECTIONS, GROUPS, PLUGINS, SETTINGS }

/**
 * A home destination as a **named, individually renderable piece**. `icon`/`label`/`id` are pure
 * nav data (the pack builds its nav control from them — the widget choice IS the variability). `header`
 * (already-built surface) and `content` (host-built screen with full logic) are only placed by the pack,
 * never rebuilt. Cf. `HomeHeaderState` — the same shape one level up.
 */
data class ShellDestination(
    val id: ShellDestinationId,
    val icon: ImageVector,
    val label: String,
    val header: HomeHeaderState,
    val content: @Composable () -> Unit,
)

/**
 * The capability surface of the home skeleton. The host (core) builds it; a [ShellPack] arranges it.
 * **A set of named pieces, not an opaque blob** — that carries the 1→3 path (declarative descriptor later).
 * E-Ink invariants (motion/accent) are NOT part of the surface — host-enforced.
 */
data class AppShellState(
    val destinations: List<ShellDestination>,
    val selectedId: ShellDestinationId,
    val onSelect: (ShellDestinationId) -> Unit,
) {
    val selected: ShellDestination get() = destinations.first { it.id == selectedId }
}
```

- [ ] **Step 2: Compiles**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/shell/AppShellState.kt
git commit -m "feat(app): AppShellState capability surface (shell-pack seam)"
```

### Task A2: ShellPack contract + form-factor resolution (pure, test-driven)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/shell/ShellPack.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/shell/ShellSelectionTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.komgareader.app.ui.shell

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class ShellSelectionTest {

    @Test
    fun `narrow width is compact`() {
        assertEquals(ShellFormFactor.COMPACT, formFactorFor(widthDp = 411))
    }

    @Test
    fun `600dp and more is expanded`() {
        assertEquals(ShellFormFactor.EXPANDED, formFactorFor(widthDp = 600))
        assertEquals(ShellFormFactor.EXPANDED, formFactorFor(widthDp = 1264))
    }

    @Test
    fun `expanded selects the default shell`() {
        assertSame(DefaultShell, ShellPackRegistry.forFormFactor(ShellFormFactor.EXPANDED))
    }

    @Test
    fun `compact selects the phone shell`() {
        assertSame(PhoneShell, ShellPackRegistry.forFormFactor(ShellFormFactor.COMPACT))
    }
}
```

- [ ] **Step 2: Test fails (types missing)**

Run: `./gradlew :app:testDebugUnitTest --tests "*ShellSelectionTest*"`
Expected: FAIL — unresolved reference `formFactorFor`/`ShellFormFactor`/`ShellPackRegistry`/`DefaultShell`/`PhoneShell`

- [ ] **Step 3: Implement contract + resolution**

> Note: `DefaultShell`/`PhoneShell` are `ShellPack` objects; their composable bodies come in A3/C1. Here only create them as objects with an empty body so the selection is testable. In A3 `DefaultShell`'s body is filled.

```kotlin
package com.komgareader.app.ui.shell

import androidx.compose.runtime.Composable

/** Contract: a pack arranges the [AppShellState] pieces into a whole home skeleton. Built-ins are
 *  Compose (approach 1); external declarative packs (approach 3) are later interpreted by a
 *  `DeclarativeShell` over the same surface. */
fun interface ShellPack {
    @Composable fun Render(state: AppShellState)
}

/** Form-factor axis (screen width), orthogonal to the device class (theme). */
enum class ShellFormFactor { COMPACT, EXPANDED }

/** Pure resolution: <600dp = compact (phone), else expanded (tablet/E-Ink). Unit-testable, Compose-free. */
fun formFactorFor(widthDp: Int): ShellFormFactor =
    if (widthDp < 600) ShellFormFactor.COMPACT else ShellFormFactor.EXPANDED

/**
 * Registry of the shell packs — analogous to [com.komgareader.app.ui.theme.UiPackRegistry], one layer up.
 * Today two built-ins, selection by form factor. An external APK pack loader
 * (approach 3, phase 4) and a manual user override plug in here later.
 */
object ShellPackRegistry {
    fun forFormFactor(formFactor: ShellFormFactor): ShellPack = when (formFactor) {
        ShellFormFactor.COMPACT -> PhoneShell
        ShellFormFactor.EXPANDED -> DefaultShell
    }
}
```

> `DefaultShell` and `PhoneShell` are created as `object ... : ShellPack` in A3 resp. C1. To make A2 compile, create **now** both as minimal objects (body replaced in A3/C1):

In `DefaultShell.kt` (stub, A3 fills the body):
```kotlin
package com.komgareader.app.ui.shell

import androidx.compose.runtime.Composable

object DefaultShell : ShellPack {
    @Composable override fun Render(state: AppShellState) { /* A3 */ }
}
```

In `PhoneShell.kt` (stub, C1 fills the body):
```kotlin
package com.komgareader.app.ui.shell

import androidx.compose.runtime.Composable

object PhoneShell : ShellPack {
    @Composable override fun Render(state: AppShellState) { /* C1 */ }
}
```

- [ ] **Step 4: Test green**

Run: `./gradlew :app:testDebugUnitTest --tests "*ShellSelectionTest*"`
Expected: PASS (4 tests)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/shell/ShellPack.kt app/src/main/kotlin/com/komgareader/app/ui/shell/DefaultShell.kt app/src/main/kotlin/com/komgareader/app/ui/shell/PhoneShell.kt app/src/test/kotlin/com/komgareader/app/ui/shell/ShellSelectionTest.kt
git commit -m "feat(app): ShellPack contract + form-factor resolution (pure, tested)"
```

### Task A3: Extract `DefaultShell` from `HomeScreen` (rendering)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/shell/DefaultShell.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt:127-329`

Goal: the **arrangement** (scaffold + `homeHeader` slot on top + `when` content + `EinkBottomBar` at the bottom + `LocalContentBottomInset` mechanics) moves into `DefaultShell`. `DefaultShell` renders **only** from `AppShellState` — no knowledge of tabs/VMs/dialogs.

- [ ] **Step 1: Fill `DefaultShell.Render`**

```kotlin
package com.komgareader.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.komgareader.app.ui.components.BottomNavItem
import com.komgareader.app.ui.components.EinkBottomBar
import com.komgareader.app.ui.components.LocalContentBottomInset
import com.komgareader.app.ui.slots.LocalResolvedSlots

/**
 * Shipped E-Ink/tablet skeleton: persistent home header on top (via the [homeHeader] slot),
 * content of the active destination behind it, floating [EinkBottomBar] as an overlay at the bottom. Behavior-
 * and pixel-identical to the previous `HomeScreen` scaffold. Only arranges — no tab/VM/dialog logic.
 */
@OptIn(ExperimentalMaterial3Api::class)
object DefaultShell : ShellPack {
    @Composable
    override fun Render(state: AppShellState) {
        val slots = LocalResolvedSlots.current
        Scaffold(
            topBar = { slots.homeHeader(state.selected.header) },
        ) { inner ->
            var barHeightPx by remember { mutableIntStateOf(0) }
            val barInset = with(LocalDensity.current) { barHeightPx.toDp() }
            Box(Modifier.fillMaxSize().padding(inner)) {
                CompositionLocalProvider(LocalContentBottomInset provides barInset) {
                    Box(Modifier.fillMaxSize()) { state.selected.content() }
                }
                EinkBottomBar(
                    items = state.destinations.map { BottomNavItem(it.icon, it.label) },
                    selectedIndex = state.destinations.indexOfFirst { it.id == state.selectedId },
                    onSelect = { idx -> state.onSelect(state.destinations[idx].id) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { barHeightPx = it.height },
                )
            }
        }
    }
}
```

- [ ] **Step 2: Rework `HomeScreen` into `HomeShellHost` — build `AppShellState`, render the resolved pack**

Replace the `Scaffold { ... }` block (today `HomeScreen.kt:127-328`) with: (a) build the `ShellDestination` list, (b) resolve the pack + render. The **whole** state + header-surface construction (today lines 79-254) **stays** in the host; only the *arrangement* (scaffold/bar/when) is gone. The per-tab `HomeHeaderState` (today inline in `topBar`) is built **per destination**.

Key structure of the new host ending (instead of the old `Scaffold`):

```kotlin
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val pack = ShellPackRegistry.forFormFactor(formFactorFor(configuration.screenWidthDp))

    // Build one header surface per destination (same logic as before in the topBar-when, now
    // encapsulated per tab). headerFor(...) returns a HomeHeaderState for the respective tab.
    val destinations = listOf(
        ShellDestination(ShellDestinationId.LIBRARY, AppIcons.Library, s.tabBrowse,
            header = libraryHeader(...), content = { LibraryScreen(...) }),
        ShellDestination(ShellDestinationId.COLLECTIONS, AppIcons.Bookmark, s.collections,
            header = collectionsHeader(...), content = { /* Collections list/detail */ }),
        ShellDestination(ShellDestinationId.GROUPS, AppIcons.Groups, s.tabGroups,
            header = groupsHeader(...), content = { GroupsScreen(...) }),
        ShellDestination(ShellDestinationId.PLUGINS, AppIcons.Plugins, s.navPlugins,
            header = pluginsHeader(...), content = { PluginsScreen(...) }),
        ShellDestination(ShellDestinationId.SETTINGS, AppIcons.Settings, s.settingsTitle,
            header = settingsHeader(...), content = { SettingsScreen(...) }),
    )
    val selectedId = ShellDestinationId.entries[selected]
    pack.Render(
        AppShellState(
            destinations = destinations,
            selectedId = selectedId,
            onSelect = { id -> onSelect(ShellDestinationId.entries.indexOf(id)) },
        )
    )
```

> **Extraction rule (DRY):** today's `topBar` `HomeHeaderState` construction (lines 133-252) is a single `when(selected)`. Split it into per-tab helpers (`libraryHeader()`/`collectionsHeader()`/…) **as private `@Composable` functions in `HomeScreen.kt`**, each returning a `HomeHeaderState`. Do **not** move the state (`query`, `typeFilter`, `filterMenuOpen`, …) and VMs — they stay in the host, the helpers close over them. The special case "collections detail open → no home header" becomes: in `collectionsHeader`, when a detail is open, return... no — header is non-null. Instead: when `openCollectionId != null`, the `content` lambda delivers the `CollectionDetailScreen` (which brings its own bar) and the host sets `selected.header` to an **empty** header (`emptyHomeHeader()`) for that case, so no second bar is shown twice. Document that at the spot.

- [ ] **Step 3: Keep the `onSelect` reset logic** — the old `EinkBottomBar.onSelect` (lines 308-322) resets `query`/`filter`/dialogs on tab switch. This logic belongs in the **host** (`onSelect` callback of the surface), not in the pack:

```kotlin
    val onSelectTab: (Int) -> Unit = { idx ->
        selected = idx
        query = ""; submitted = ""; typeFilter.value = emptySet(); downloadedOnly = false
        filterMenuOpen = false; pluginFilterMenuOpen = false
        showCreateGroup = false; showCreateCollection = false; openCollectionId = null
        showRepoMgmt = false; pluginsVm.setQuery("")
    }
```

(map `AppShellState.onSelect` to `onSelectTab`.)

- [ ] **Step 4: Compiles + existing tests green**

Run: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all existing tests PASS (safety net for the behavior-preserving refactor)

- [ ] **Step 5: E2E — default shell pixel-identical**

Run: start emulator `eink_test`, install the app (`./gradlew :app:installDebug`), click through all 5 tabs, open search + library filter + collections detail.
Expected: visually **identical** to before — bottom bar at the bottom, header on top, all tabs/search/filter work, reader opens normally. Screenshot library + collections detail.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/shell/DefaultShell.kt app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt
git commit -m "refactor(app): HomeScreen → HomeShellHost + DefaultShell (behavior-preserving)"
```

---

## Phase B — selection seam wired (no behavior change)

> Phase A already has the resolution in the host (`ShellPackRegistry.forFormFactor(formFactorFor(screenWidthDp))`). Phase B only verifies that real widths still select `DefaultShell`, and documents the orthogonality.

### Task B1: Verify the selection on emulator widths

- [ ] **Step 1: Confirm the default path** — on `eink_test` (1264dp wide) `DefaultShell` must be selected.

Run: temporarily `Log.d("shell", formFactorFor(...).name)` in the host; start the app; check logcat.
Expected: `EXPANDED` → DefaultShell. Remove the log afterwards.

- [ ] **Step 2: Commit** (only if docs/comments changed)

```bash
git commit -at the "docs(app): form-factor orthogonality documented at HomeShellHost" || true
```

---

## Phase C — phone shell as the swap proof

### Task C1: `PhoneShell` with drawer nav

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/shell/PhoneShell.kt`

Different arrangement from the **same** `AppShellState`: top bar with burger + active header, nav as `ModalNavigationDrawer` (destinations as a list), content below. Proves: skeleton replaceable, nav in another place, **no** core code changed.

- [ ] **Step 1: Implement `PhoneShell.Render`**

```kotlin
package com.komgareader.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.komgareader.app.ui.icons.AppIcons
import com.komgareader.app.ui.slots.LocalResolvedSlots
import kotlinx.coroutines.launch

/**
 * Swap-proof built-in for the **compact** form factor: the same capabilities, fundamentally different arrangement —
 * nav as a drawer (burger top-left) instead of a bottom bar. Consumes the **same** [AppShellState] as
 * [DefaultShell], renders the same host-built `header`/`content` pieces. No core code is touched.
 * E-Ink invariants stay host-enforced (check drawer animations against the existing animation gates).
 */
@OptIn(ExperimentalMaterial3Api::class)
object PhoneShell : ShellPack {
    @Composable
    override fun Render(state: AppShellState) {
        val slots = LocalResolvedSlots.current
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        ModalNavigationDrawer(
            drawerState = drawer,
            drawerContent = {
                ModalDrawerSheet {
                    state.destinations.forEach { d ->
                        NavigationDrawerItem(
                            icon = { Icon(d.icon, contentDescription = null) },
                            label = { Text(d.label) },
                            selected = d.id == state.selectedId,
                            onClick = {
                                state.onSelect(d.id)
                                scope.launch { drawer.close() }
                            },
                        )
                    }
                }
            },
        ) {
            Scaffold(
                topBar = {
                    Column {
                        TopAppBar(
                            title = { Text(state.selected.label) },
                            navigationIcon = {
                                IconButton(onClick = { scope.launch { drawer.open() } }) {
                                    Icon(AppIcons.Menu, contentDescription = null)
                                }
                            },
                        )
                        slots.homeHeader(state.selected.header)
                    }
                },
            ) { inner ->
                Box(Modifier.fillMaxSize().padding(inner)) { state.selected.content() }
            }
        }
    }
}
```

> If `AppIcons.Menu` does not exist: use an existing burger/list icon of the registry (check via `grep "val " app/.../icons/AppIcons.kt`) or add one (icon system: `komga-eink-ui-polish` skill).

- [ ] **Step 2: Compiles**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: E2E — phone shell on a compact profile**

Run: create/use an AVD with compact width (`emulator -avd <phone> -dpi-device …`, ~411dp) OR `adb shell wm size 411x914 && adb shell wm density 420`, start the app.
Expected: burger top-left → drawer with 5 destinations; selection switches tab; same header + content; reader opens normally. On `eink_test` (expanded) still bottom bar. `adb shell wm size reset` afterwards.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/shell/PhoneShell.kt
git commit -m "feat(app): PhoneShell (drawer nav) as form-factor swap proof"
```

---

## Phase D — docs follow-up (docs-match-code) + skill

### Task D1: `architecture-seams.md` + `big-picture` actual state

**Files:**
- Modify: `.claude/rules/architecture-seams.md` (UI slot seam section)

- [ ] **Step 1:** In the UI slot seam section, add one line "Shell-pack layer (actual, 2026-06-12): `AppShellState`/`ShellPack`/`DefaultShell`/`PhoneShell` built, selection `formFactorFor` via `ShellPackRegistry`, NavHost/reader untouched". In `big-picture-and-goals.md`: move the shell-pack table row from "should" to "built" and update the docs-match-code block.

- [ ] **Step 2: Commit**

```bash
git add .claude/rules/architecture-seams.md .claude/rules/big-picture-and-goals.md
git commit -m "docs(rules): shell-pack seam brought up to actual state (docs-match-code)"
```

### Task D2: Rename skill `plugin-domain` → `komga-plugins` + add the shell pattern

**Files:**
- Rename: `.claude/skills/plugin-domain/` → `.claude/skills/komga-plugins/`
- Modify: `.claude/skills/komga-plugins/SKILL.md` (frontmatter `name:` + content)

- [ ] **Step 1: Rename the directory**

```bash
git mv .claude/skills/plugin-domain .claude/skills/komga-plugins
```

- [ ] **Step 2:** In `SKILL.md`, set the frontmatter `name:` to `komga-plugins`. In pillar 3 ("recipe: making a subsystem pluggable"), add a reference that the **shell-pack layer** (`AppShellState`/`DefaultShell`/`PhoneShell`, form-factor seam) is the latest reference implementation of the recipe — with the **refined data-vs-composable cut** (pure-presentation-over-data pieces like nav go in as data, because the widget choice is the variability; logic-bound ones as host-built composables) and the **1→3 path** (named pieces → declarative descriptor). References to the spec + `big-picture` (ui-modularity).

- [ ] **Step 3: Check references** — other files naming the old name:

Run: `grep -rn "plugin-domain" .claude/ docs/ 2>/dev/null`
Expected: found references (e.g. `MEMORY.md` pointer, other rules) updated to `komga-plugins`.

- [ ] **Step 4: Commit**

```bash
git add .claude/skills/ .claude/rules/ docs/
git commit -m "docs(skill): plugin-domain → komga-plugins + shell-pack pattern added"
```

---

## Self-review (plan against spec)

- **§2 3 layers / §5 surface** → Task A1 (`AppShellState`/`ShellDestination`/`ShellDestinationId`). ✓
- **§3 approach 1 / 1→3 condition (named pieces)** → A1 (surface is a set of named pieces, not a blob). ✓
- **§4 core nav ⟂ shell cut, reader untouched** → A3 (NavHost/reader not touched; only `HomeScreen` internals). ✓
- **§5 data-vs-composable** → A1 (nav = `icon`/`label`/`id` data; `content`/`header` composables) + A3/C1 (packs build the nav widget themselves). ✓
- **§6 form-factor trigger (auto by width)** → A2 (`formFactorFor`) + A3 wiring. User override = should, no task (correct). ✓
- **§7 phases A→B→C** → Phase A/B/C. ✓
- **§8 invariants host-enforced** → DefaultShell/PhoneShell use `LocalResolvedSlots`/Locals, set no policy. ✓
- **§9 tests** → A2 (pure selection + fallback-via-registry) + A3/C1 E2E. ✓
- **Skill rename** → D2. ✓
```
