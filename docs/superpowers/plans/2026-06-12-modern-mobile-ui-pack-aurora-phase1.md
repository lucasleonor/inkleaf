# Aurora modern-mobile look — Phase 1 (in-tree) implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a distinctive modern-mobile look "Aurora" (dark + light) as an in-tree `UiPack` that applies in smartphone display mode — with its own colour scheme (slate/deeper-grey + cobalt), floating pill bottom nav and card series tiles.

**Architecture:** Aurora is another `UiPack` behind the existing theme-pack seam (`packFor(behavior)`), selected for the LCD device class (= `DisplayMode.SMARTPHONE`). The mobile nav is a new `ShellNavStyle.FLOATING_NAV`, rendered by the host-owned `DeclarativeShell`; the card tile is a `tiles` slot pack, fed into the host (`MainActivity`/`HomeShellHost`) only when smartphone is active. Reader/engines stay core, they only inherit the theme. Existing device-class looks (Mono/Kaleido) and the `LcdPack` fallback stay untouched.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3, JUnit (pure unit tests in `:ui-api`/`:app`), Android emulator (Boox dimensions + smartphone) for the E2E visual check.

**Reference spec:** `docs/superpowers/specs/2026-06-12-modern-mobile-ui-pack-aurora-design.md` (§2 tokens binding). Phase 2 (declarative `ui_pack.json` schema) is a **separate** plan, derived from this reference after phase 1.

---

## File Structure

**New:**
- `ui-api/src/main/kotlin/com/komgareader/ui/theme/AuroraPack.kt` — the Aurora `UiPack` (light/dark color schemes, shapes, typo, design tokens). Responsibility: the full look of a device class as data.
- `ui-api/src/test/kotlin/com/komgareader/ui/theme/AuroraPackTest.kt` — token/schema asserts.
- `app/src/main/kotlin/com/komgareader/app/ui/shell/FloatingNavBar.kt` — the floating pill bottom nav (token-driven: shadow on LCD, else border).
- `app/src/main/kotlin/com/komgareader/app/ui/shell/AuroraShell.kt` — pure `auroraShellOverride(DisplayMode)` (FLOATING_NAV in smartphone mode).
- `app/src/test/kotlin/com/komgareader/app/ui/shell/AuroraShellTest.kt` — override logic.
- `app/src/main/kotlin/com/komgareader/app/ui/components/AuroraSeriesTile.kt` — card tile (`TilesSlot`).
- `app/src/debug/kotlin/com/komgareader/app/ui/theme/AuroraPackPreview.kt` — swap proof theme.
- `app/src/debug/kotlin/com/komgareader/app/ui/shell/FloatingNavShellPreview.kt` — swap proof shell.

**Changed:**
- `ui-api/.../ui/theme/UiPack.kt` — `packFor` LCD branch → `AuroraPack`; `UiPackRegistry` (in `UiPackRegistry.kt`) lists Aurora.
- `ui-api/.../ui/shell/ShellDescriptor.kt` — `ShellNavStyle` += `FLOATING_NAV`.
- `app/.../ui/shell/DeclarativeShell.kt` — `FLOATING_NAV` branch → `FloatingNavShell`.
- `ui-api/src/test/.../theme/UiPackTest.kt` — expectation LCD → Aurora.
- `app/.../MainActivity.kt` — `slotPack` (Aurora tiles in smartphone mode) into `KomgaReaderTheme`.
- `app/.../ui/home/HomeScreen.kt` (`HomeShellHost`) — Aurora shell override.
- `.claude/rules/architecture-seams.md` + `big-picture-and-goals.md` — docs-match-code (Aurora + FLOATING_NAV).

---

## Task 1: AuroraPack (theme — UiPack)

**Files:**
- Create: `ui-api/src/main/kotlin/com/komgareader/ui/theme/AuroraPack.kt`
- Test: `ui-api/src/test/kotlin/com/komgareader/ui/theme/AuroraPackTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.komgareader.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuroraPackTest {
    @Test fun `id is aurora`() = assertEquals("aurora", AuroraPack.id)

    @Test fun `dark colorScheme traegt Slate-Grey + Cobalt`() {
        val cs = AuroraPack.colorScheme(dark = true)
        assertEquals(Color(0xFF15171C), cs.background)
        assertEquals(Color(0xFF1C1F26), cs.surface)
        assertEquals(Color(0xFF3D5AFE), cs.primary)
    }

    @Test fun `light colorScheme traegt Deeper-Grey + dark Dock`() {
        val cs = AuroraPack.colorScheme(dark = false)
        assertEquals(Color(0xFFCDD1D9), cs.background)
        assertEquals(Color(0xFF959CAA), cs.surfaceVariant) // nav dock (darker than bg)
        assertEquals(Color(0xFF3D5AFE), cs.primary)
    }

    @Test fun `designTokens = LCD class, cobalt accent, 16dp, shadows`() {
        val t = AuroraPack.designTokens(dark = true)
        assertEquals(Color(0xFF3D5AFE), t.accent)
        assertEquals(16.dp, t.cornerRadius)
        assertTrue(t.usesShadows)
    }

    @Test fun `shapes are soft 16dp medium`() =
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(16.dp), AuroraPack.shapes.medium)
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :ui-api:testDebugUnitTest --tests "com.komgareader.ui.theme.AuroraPackTest"`
Expected: FAIL — `AuroraPack` is unknown (compile error / unresolved reference).

- [ ] **Step 3: Write minimal implementation**

```kotlin
package com.komgareader.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp

// ── Aurora colour roles (spec §2) ──────────────────────────────────────────────
private val Cobalt = Color(0xFF3D5AFE)

private val AuroraDark = darkColorScheme(
    primary = Cobalt, onPrimary = Color.White,
    primaryContainer = Color(0xFF262C45), onPrimaryContainer = Color(0xFFAEB7F5),
    background = Color(0xFF15171C), onBackground = Color(0xFFE9EAEE),
    surface = Color(0xFF1C1F26), onSurface = Color(0xFFE9EAEE),
    surfaceVariant = Color(0xFF1C1F26), onSurfaceVariant = Color(0xFF9296A0),
    outline = Color(0xFF2E313A), outlineVariant = Color(0xFF3A3E48),
)

private val AuroraLight = lightColorScheme(
    primary = Cobalt, onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE0FF), onPrimaryContainer = Color(0xFF11205E),
    background = Color(0xFFCDD1D9), onBackground = Color(0xFF1A1D24),
    surface = Color(0xFFC3C8D1), onSurface = Color(0xFF1A1D24),
    surfaceVariant = Color(0xFF959CAA), onSurfaceVariant = Color(0xFF3F4450), // nav dock + icon
    outline = Color(0xFFB1B7C2), outlineVariant = Color(0xFFBFC4CE),
)

// ── Soft shapes (large, modern) ────────────────────────────────────────────────
private val AuroraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
)

// ── Typography: system font, modern-tuned (bold + tight headlines) ─────────────
private val AuroraBase = Typography()
private val AuroraTypography = AuroraBase.copy(
    headlineSmall = AuroraBase.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = AuroraBase.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = AuroraBase.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = AuroraBase.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

/**
 * Aurora: distinctive modern-mobile look (LCD device class). Slate/deeper-grey + cobalt, soft large
 * radii, depth via shadows, motion allowed. Fourth [UiPack] behind the theme seam; selected in
 * smartphone mode (`packFor`). Spec: `2026-06-12-modern-mobile-ui-pack-aurora-design.md` §2.
 */
val AuroraPack: UiPack = object : UiPack {
    override val id = "aurora"
    override fun colorScheme(dark: Boolean) = if (dark) AuroraDark else AuroraLight
    override fun designTokens(dark: Boolean) = DesignTokens(
        accent = Cobalt,
        onAccent = Color.White,
        usesShadows = true,
        cardElevation = 3.dp,
        cornerRadius = 16.dp,
    )
    override val shapes = AuroraShapes
    override val typography = AuroraTypography
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :ui-api:testDebugUnitTest --tests "com.komgareader.ui.theme.AuroraPackTest"`
Expected: PASS (5 tests green).

- [ ] **Step 5: Commit**

```bash
git add ui-api/src/main/kotlin/com/komgareader/ui/theme/AuroraPack.kt ui-api/src/test/kotlin/com/komgareader/ui/theme/AuroraPackTest.kt
git commit -m "feat(ui-pack): AuroraPack — modern-mobile theme (dark+light, cobalt, soft shapes)"
```

---

## Task 2: packFor → Aurora for the LCD device class

**Files:**
- Modify: `ui-api/src/main/kotlin/com/komgareader/ui/theme/UiPack.kt` (`packFor`, line ~225)
- Modify: `ui-api/src/main/kotlin/com/komgareader/ui/theme/UiPackRegistry.kt:22` (`builtIns`)
- Test: `ui-api/src/test/kotlin/com/komgareader/ui/theme/UiPackTest.kt:26,47`

- [ ] **Step 1: Update the failing test (expectation LCD → Aurora)**

In `UiPackTest.kt`, change the LCD line and check Aurora in the registry:

```kotlin
// was: assertSame(LcdPack, packFor(lcd))
assertSame(AuroraPack, packFor(lcd))
```
And add to the registry test (LcdPack stays resolvable by id as fallback):

```kotlin
assertSame(AuroraPack, UiPackRegistry.byId("aurora"))
assertSame(LcdPack, UiPackRegistry.byId("lcd"))
```

> The existing line `assertEquals(designTokensFor(lcd, dark = true), LcdPack.designTokens(true))` stays unchanged — it tests `LcdPack` directly, not the selection.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :ui-api:testDebugUnitTest --tests "com.komgareader.ui.theme.UiPackTest"`
Expected: FAIL — `packFor(lcd)` still returns `LcdPack`, not `AuroraPack`.

- [ ] **Step 3: Implementation**

In `UiPack.kt`, reroute the `packFor` LCD branch (Mono/Kaleido unchanged):

```kotlin
fun packFor(behavior: DisplayBehavior): UiPack = when {
    !behavior.allowsAccentColor -> MonoEinkPack
    !behavior.allowsMotion -> KaleidoPack
    else -> AuroraPack   // was: LcdPack — LcdPack stays in the registry as generic fallback
}
```

In `UiPackRegistry.kt:22`, add Aurora to the list (LcdPack stays):

```kotlin
private val builtIns: List<UiPack> = listOf(MonoEinkPack, KaleidoPack, AuroraPack, LcdPack)
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :ui-api:testDebugUnitTest --tests "com.komgareader.ui.theme.UiPackTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add ui-api/src/main/kotlin/com/komgareader/ui/theme/UiPack.kt ui-api/src/main/kotlin/com/komgareader/ui/theme/UiPackRegistry.kt ui-api/src/test/kotlin/com/komgareader/ui/theme/UiPackTest.kt
git commit -m "feat(ui-pack): packFor selects Aurora for the LCD class (Lcd stays fallback)"
```

---

## Task 3: ShellNavStyle FLOATING_NAV + pure Aurora shell override

**Files:**
- Modify: `ui-api/src/main/kotlin/com/komgareader/ui/shell/ShellDescriptor.kt:7`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/shell/DeclarativeShell.kt:52-55` (temporary branch, keep the build green)
- Create: `app/src/main/kotlin/com/komgareader/app/ui/shell/AuroraShell.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/shell/AuroraShellTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.komgareader.app.ui.shell

import com.komgareader.domain.model.DisplayMode
import com.komgareader.ui.shell.ShellDescriptor
import com.komgareader.ui.shell.ShellNavStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuroraShellTest {
    @Test fun `smartphone-modus enforces floating nav`() =
        assertEquals(ShellDescriptor(ShellNavStyle.FLOATING_NAV), auroraShellOverride(DisplayMode.SMARTPHONE))

    @Test fun `eink mode no override`() =
        assertNull(auroraShellOverride(DisplayMode.EINK))
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.shell.AuroraShellTest"`
Expected: FAIL — `auroraShellOverride` and `ShellNavStyle.FLOATING_NAV` unknown.

- [ ] **Step 3: Implementation**

In `ShellDescriptor.kt:7`, extend the enum additively:

```kotlin
enum class ShellNavStyle { BOTTOM_BAR, DRAWER, FLOATING_NAV }
```

In `DeclarativeShell.kt`, keep the `when` exhaustive (temporarily BottomBarShell, replaced in Task 4):

```kotlin
override fun Render(state: AppShellState) = when (descriptor.navStyle) {
    ShellNavStyle.BOTTOM_BAR -> BottomBarShell(state)
    ShellNavStyle.DRAWER -> DrawerShell(state)
    ShellNavStyle.FLOATING_NAV -> BottomBarShell(state) // TODO Task 4: FloatingNavShell
}
```

New file `AuroraShell.kt`:

```kotlin
package com.komgareader.app.ui.shell

import com.komgareader.domain.model.DisplayMode
import com.komgareader.ui.shell.ShellDescriptor
import com.komgareader.ui.shell.ShellNavStyle

/**
 * Aurora is the smartphone look → its nav is the floating pill bottom nav (FLOATING_NAV),
 * regardless of form factor. Pure function (testable). The host combines: an L2 UI-pack override
 * beats this Aurora default (see HomeShellHost). E-Ink mode → no override (form-factor default).
 */
fun auroraShellOverride(mode: DisplayMode): ShellDescriptor? =
    if (mode == DisplayMode.SMARTPHONE) ShellDescriptor(ShellNavStyle.FLOATING_NAV) else null
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.shell.AuroraShellTest"`
Expected: PASS. Also `./gradlew :app:compileDebugKotlin` green (when exhaustive).

- [ ] **Step 5: Commit**

```bash
git add ui-api/src/main/kotlin/com/komgareader/ui/shell/ShellDescriptor.kt app/src/main/kotlin/com/komgareader/app/ui/shell/AuroraShell.kt app/src/main/kotlin/com/komgareader/app/ui/shell/DeclarativeShell.kt app/src/test/kotlin/com/komgareader/app/ui/shell/AuroraShellTest.kt
git commit -m "feat(shell): ShellNavStyle.FLOATING_NAV + pure auroraShellOverride"
```

---

## Task 4: FloatingNavBar + FloatingNavShell

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/shell/FloatingNavBar.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/shell/DeclarativeShell.kt` (FLOATING_NAV branch + `FloatingNavShell`)

> Pure UI (Compose) — verified via preview (Task 7) + emulator (Task 8), no unit test. Mechanics 1:1 from `BottomBarShell` (inset logic), only the bar swapped (`shared-structure-before-variants`).

- [ ] **Step 1: Write FloatingNavBar**

`FloatingNavBar.kt`:

```kotlin
package com.komgareader.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.komgareader.app.ui.components.BottomNavItem
import com.komgareader.ui.theme.LocalDesignTokens

/**
 * Floating pill bottom nav for the Aurora/mobile look: 20dp pill all around, depth via shadow
 * (LCD: `tokens.usesShadows`) instead of border, active item as a filled accent pill behind the icon.
 * Token-driven (accent/elevation) — the same `BottomNavItem` contract as [com.komgareader.app.ui.components.EinkBottomBar].
 */
@Composable
fun FloatingNavBar(
    items: List<BottomNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalDesignTokens.current
    val shape = RoundedCornerShape(24.dp)
    val dock = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
        val base = Modifier.fillMaxWidth()
        val withDepth = if (tokens.usesShadows) {
            base.shadow(tokens.cardElevation + 5.dp, shape, clip = false).clip(shape).background(dock)
        } else {
            base.clip(shape).background(dock).border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
        }
        Row(
            withDepth.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEachIndexed { index, item ->
                FloatingNavCell(item, index == selectedIndex, { onSelect(index) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FloatingNavCell(item: BottomNavItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val accent = LocalDesignTokens.current.accent
    val onAccent = LocalDesignTokens.current.onAccent
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(width = 40.dp, height = 28.dp)
                .clip(RoundedCornerShape(99.dp))
                .then(if (selected) Modifier.background(accent) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(20.dp),
                tint = if (selected) onAccent else inactive)
        }
        Spacer(Modifier.height(3.dp))
        Text(item.label, fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else inactive)
    }
}
```

- [ ] **Step 2: Add FloatingNavShell to DeclarativeShell + switch the branch**

In `DeclarativeShell.kt`: add the import (`androidx.compose.material3.Scaffold` etc. are present) and the FLOATING_NAV branch + the private function. `FloatingNavShell` is `BottomBarShell` verbatim, only `EinkBottomBar` → `FloatingNavBar`:

```kotlin
ShellNavStyle.FLOATING_NAV -> FloatingNavShell(state)
```
```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FloatingNavShell(state: AppShellState) {
    val slots = LocalResolvedSlots.current
    Scaffold(
        topBar = { state.selected.header?.let { slots.homeHeader(it) } },
    ) { inner ->
        var barHeightPx by remember { mutableIntStateOf(0) }
        val barInset = with(LocalDensity.current) { barHeightPx.toDp() }
        Box(Modifier.fillMaxSize().padding(inner)) {
            CompositionLocalProvider(LocalContentBottomInset provides barInset) {
                Box(Modifier.fillMaxSize()) { state.selected.content() }
            }
            FloatingNavBar(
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
```

- [ ] **Step 3: Verify build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/shell/FloatingNavBar.kt app/src/main/kotlin/com/komgareader/app/ui/shell/DeclarativeShell.kt
git commit -m "feat(shell): FloatingNavBar + FloatingNavShell for the FLOATING_NAV style"
```

---

## Task 5: AuroraSeriesTile (card tile, tiles slot)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/AuroraSeriesTile.kt`

> UI slot pack; render path identical to `DefaultSeriesTile`, only the frame = card (radius from `tokens.cornerRadius`, shadow instead of border on LCD). Cover loading + E-Ink filter (`FilteredAsyncImage`) stay host-enforced. Verification via emulator (Task 8).

- [ ] **Step 1: Write AuroraSeriesTile**

```kotlin
package com.komgareader.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import com.komgareader.app.data.coil.SourceCover
import com.komgareader.ui.icons.AppIcons
import com.komgareader.ui.slots.TileState
import com.komgareader.ui.theme.LocalDesignTokens

/**
 * Aurora card tile (`tiles` slot): like [DefaultSeriesTile], but as a raised card — corner radius from
 * [LocalDesignTokens] (16dp), depth via shadows (`usesShadows`). On E-Ink this slot is never
 * selected (only smartphone mode feeds it), hence pure LCD card look.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuroraSeriesTile(state: TileState, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val tokens = LocalDesignTokens.current
    val shape = RoundedCornerShape(tokens.cornerRadius)
    val request = remember(state.series.sourceId, state.series.remoteId) {
        ImageRequest.Builder(ctx)
            .data(SourceCover(state.series.sourceId, state.series.remoteId, isSeries = true))
            .crossfade(false).build()
    }
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .shadow(if (tokens.usesShadows) tokens.cardElevation + 2.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = state.onClick, onLongClick = state.onLongClick),
    ) {
        FilteredAsyncImage(
            model = request,
            contentDescription = state.series.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(24.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), CircleShape)
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (state.isLocal) AppIcons.Local else AppIcons.Cloud,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        TileTitleBand(state.series.title, Modifier.align(Alignment.BottomStart))
    }
}
```
(`import androidx.compose.ui.unit.dp` to add.)

- [ ] **Step 2: Verify build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/AuroraSeriesTile.kt
git commit -m "feat(tiles): AuroraSeriesTile — card tile for the Aurora look"
```

---

## Task 6: Wire Aurora into the host (slotPack + shell override)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt` (~line 137-147)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt` (`HomeShellHost`, ~line 356-366)

> Wiring; verified via emulator (Task 8). No new unit logic (the pure selection is Task 2/3).

- [ ] **Step 1: MainActivity — feed the Aurora tiles slot in smartphone mode**

In `MainActivity.kt`, right before the `KomgaReaderTheme(...)` call (displayMode is already computed at line 137):

```kotlin
// Aurora card tiles only in smartphone mode (LCD); E-Ink keeps the default tile.
val slotPack = remember(displayMode) {
    if (displayMode == DisplayMode.SMARTPHONE) {
        UiSlotPack(tiles = { s, m -> AuroraSeriesTile(s, m) })
    } else {
        UiSlotPack()
    }
}
```
And extend the call:
```kotlin
KomgaReaderTheme(themeMode = themeMode, slotPack = slotPack, tokenOverride = tokenOverride) {
```
Add imports: `com.komgareader.app.ui.components.AuroraSeriesTile`, `com.komgareader.ui.slots.UiSlotPack`.

- [ ] **Step 2: HomeShellHost — Aurora shell override with L2 precedence**

In `HomeScreen.kt`, read `displayMode` (SettingsViewModel has `displayMode`, cf. MainActivity) and combine the override:

```kotlin
val displayModeStr by settingsVm.displayMode.collectAsState()
val displayMode = runCatching { DisplayMode.valueOf(displayModeStr) }.getOrDefault(DisplayMode.EINK)
// An L2 UI-pack override beats the Aurora default; with neither → form-factor default.
val effectiveOverride = shellOverride ?: auroraShellOverride(displayMode)
val pack = ShellPackRegistry.forFormFactor(
    resolveFormFactor(layoutMode, configuration.screenWidthDp),
    effectiveOverride,
)
```
Add imports: `com.komgareader.app.ui.shell.auroraShellOverride`, `com.komgareader.domain.model.DisplayMode`.

- [ ] **Step 3: Verify build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/MainActivity.kt app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt
git commit -m "feat(ui-pack): Aurora wired into the host (card tiles + FLOATING_NAV in smartphone mode)"
```

---

## Task 7: Debug previews (swap proofs)

**Files:**
- Create: `app/src/debug/kotlin/com/komgareader/app/ui/theme/AuroraPackPreview.kt`
- Create: `app/src/debug/kotlin/com/komgareader/app/ui/shell/FloatingNavShellPreview.kt`

> `@Preview` (debug only, no user setting) — proves the look in the Android Studio preview without an emulator. Pattern: existing `*SlotPreview.kt`.

- [ ] **Step 1: AuroraPackPreview (dark + light)**

```kotlin
package com.komgareader.app.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Preview(name = "Aurora dark") @Preview(name = "Aurora light")
@Composable
private fun AuroraPackPreview() {
    // Apply the pack directly (without device-class resolution), both modes via systemDark preview.
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    MaterialTheme(colorScheme = AuroraPack.colorScheme(dark), shapes = AuroraPack.shapes, typography = AuroraPack.typography) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp)) {
                Text("Library", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}
```

- [ ] **Step 2: FloatingNavShellPreview**

```kotlin
package com.komgareader.app.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.komgareader.app.ui.components.BottomNavItem
import com.komgareader.ui.icons.AppIcons
import com.komgareader.ui.theme.AuroraPack

@Preview(name = "Aurora FloatingNavBar")
@Composable
private fun FloatingNavBarPreview() {
    MaterialTheme(colorScheme = AuroraPack.colorScheme(dark = true)) {
        Surface(color = MaterialTheme.colorScheme.background) {
            FloatingNavBar(
                items = listOf(
                    BottomNavItem(AppIcons.Library, "Library"),
                    BottomNavItem(AppIcons.Collections, "Collections"),
                    BottomNavItem(AppIcons.Settings, "More"),
                ),
                selectedIndex = 0,
                onSelect = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
```
> If an icon name (`AppIcons.Collections`/`Library`) does not exist: pick an existing IconKey via `grep "val " ui-api/src/main/kotlin/com/komgareader/ui/icons/AppIcons*.kt`. The preview must not break the build.

- [ ] **Step 3: Verify build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/debug/kotlin/com/komgareader/app/ui/theme/AuroraPackPreview.kt app/src/debug/kotlin/com/komgareader/app/ui/shell/FloatingNavShellPreview.kt
git commit -m "test(ui-pack): Aurora theme + floating nav previews (swap proof)"
```

---

## Task 8: Full test suite + emulator E2E

**Files:** none (verification).

- [ ] **Step 1: Unit tests green**

Run: `./gradlew :ui-api:testDebugUnitTest :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, no errors.

- [ ] **Step 2: Build the debug APK**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Emulator — smartphone mode, check the look**

Install on a smartphone AVD (e.g. pixels, LCD), open the app, Settings → Display mode → **Smartphone**. Expected, visible:
- Library: **card tiles** (rounded 16dp corners, shadow), crisp covers.
- Bottom: **floating pill bottom nav**, active item as a **cobalt pill**.
- Switch dark/light (theme mode): Dark = slate `#15171C`, Light = deeper-grey `#CDD1D9` with a **darker nav dock**.

Save screenshots dark + light (proof of "done").

- [ ] **Step 4: Regression — E-Ink unchanged**

Display mode → **E-Ink**: library shows the default tile again (4dp border, no shadow), bottom bar = `EinkBottomBar`, monochrome. Proves: Aurora is cleanly limited to smartphone mode.

- [ ] **Step 5: Commit (only if verification required fixes)**

```bash
git add -A && git commit -m "fix(ui-pack): Aurora emulator fine-tuning"
```

---

## Task 9: docs-match-code (mandatory, same branch)

**Files:**
- Modify: `.claude/rules/architecture-seams.md` (theme-pack seam: fourth built-in `AuroraPack`, LCD class → Aurora; shell: `ShellNavStyle.FLOATING_NAV` + `FloatingNavShell`)
- Modify: `.claude/rules/big-picture-and-goals.md` (theme-pack line: Aurora as the LCD look; ui-modularity "built" list)

- [ ] **Step 1: Bring the rules up to actual state** — add one concise actual-state paragraph each (date 2026-06-12): `AuroraPack` is the fourth theme built-in, `packFor(LCD)→Aurora` (Lcd fallback), new `FLOATING_NAV` shell, card tiles via the `tiles` slot in smartphone mode; reader untouched. **Phase 2 (declarative `ui_pack.json` theme) stays a should.** Do not claim any type as real that does not exist.

- [ ] **Step 2: Commit**

```bash
git add .claude/rules/architecture-seams.md .claude/rules/big-picture-and-goals.md
git commit -m "docs(ui-pack): docs-match-code — Aurora theme + FLOATING_NAV shell (actual)"
```

---

## Self-review (performed by the plan author)

**Spec coverage:** §2 tokens → Task 1. §3.1 AuroraPack → Task 1. §3.2 selection (packFor/LcdPack fallback) → Task 2. §3.3 FLOATING_NAV shell → Task 3+4. §3.4 card tiles → Task 5+6. §3.5 reader only theme → no task (deliberate, no reader change). §6 tests → Task 1-3 (pure) + 7 (preview) + 8 (E2E). docs-match-code → Task 9. **Phase 2 (§4) deliberately NOT in this plan** (separate plan after phase 1).

**Placeholders:** none — every code step carries complete code.

**Type consistency:** `AuroraPack`, `auroraShellOverride`, `ShellNavStyle.FLOATING_NAV`, `FloatingNavBar`, `FloatingNavShell`, `AuroraSeriesTile`, `UiSlotPack(tiles=…)`, `TileState` — used identically throughout. `BottomNavItem` contract from `EinkBottomBar` reused.

**Open verification points (to check during the build, not a plan gap):** exact IconKey names in the preview (Task 7 Step 2 note); `SettingsViewModel.displayMode` exists (proven by MainActivity); light-mode nav-dock contrast on the emulator (Task 8).
