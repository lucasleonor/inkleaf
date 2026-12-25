# Declarative ui_pack.json theme (Phase 2 / 2a) — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Extend the `theme` section of an external `ui_pack.json` to a **full, host-rendered look** (color roles light+dark, radius, elevation, typo), so that an external data-only APK delivers the same look as the in-tree `AuroraPack` — purely declarative, E-Ink host-gated.

**Architecture:** Pure data in `domain` (`ThemeSpec`), tolerant parsing in `data` (`parseUiPackSpec`), translation into a runtime `UiPack` only in `:app` (`toUiPackOrNull`), host (`KomgaReaderTheme`) replaces the device-class pack with the external one — only when `DisplayBehavior.allowsAccentColor`. Old flat `accent`/`cornerRadius` packs stay valid via the existing `tokenOverride` path.

**Tech Stack:** Kotlin, Compose Material 3, org.json (data), JUnit5, Android emulator.

**Reference spec:** `docs/superpowers/specs/2026-06-12-ui-pack-declarative-theme-phase2-design.md` (binding). Builds on the merged Phase-1 `AuroraPack` (the reference look, §2 there).

---

## File Structure

**New:**
- `domain/src/main/kotlin/com/komgareader/domain/model/ThemeSpec.kt` — pure theme data (`ThemeSpec`/`ColorRolesSpec`/`TypoSpec`).
- `data/src/test/.../plugin/UiPackParserThemeTest.kt` — new parser tests (or extend the existing file).
- `app/src/main/kotlin/com/komgareader/app/ui/pack/UiPackTheme.kt` — `UiPackSpec.toUiPackOrNull()` + helpers (runtime `UiPack` construction).
- `app/src/test/.../ui/pack/UiPackThemeTest.kt` — converter tests.
- `docs/ui-packs/README.md` — schema reference + Aurora example + walkthrough.
- `plugin/komga-ui-pack-aurora/` — external data-only Aurora APK (template: `plugin/komga-ui-pack-sample/`).

**Changed:**
- `domain/.../model/UiPackSpec.kt` — `val theme: ThemeSpec? = null` + `hasAnyOverride`.
- `data/.../plugin/UiPackParser.kt` — parse `theme.light/dark/elevation/typography`.
- `app/.../ui/theme/Theme.kt` — `KomgaReaderTheme(externalPack: UiPack? = null)` + gate.
- `app/.../MainActivity.kt` — pass in `externalPack = activeUiPack?.toUiPackOrNull()`.
- `KomgaReaderPlugins/repo.json` (distribution repo) — `ui_pack` entry Aurora.
- `.claude/rules/architecture-seams.md` + `big-picture-and-goals.md` — docs-match-code.

---

## Task 1: domain — ThemeSpec + UiPackSpec.theme

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/ThemeSpec.kt`
- Modify: `domain/src/main/kotlin/com/komgareader/domain/model/UiPackSpec.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/model/UiPackSpecThemeTest.kt`

- [ ] **Step 1: Write the failing test**
```kotlin
package com.komgareader.domain.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiPackSpecThemeTest {
    private fun spec(theme: ThemeSpec? = null) =
        UiPackSpec(packageName = "p", displayName = "d", abiVersion = 2, theme = theme)

    @Test fun `theme with colors counts as override`() =
        assertTrue(spec(ThemeSpec(dark = ColorRolesSpec(background = "#15171C"))).hasAnyOverride)

    @Test fun `empty spec is no override`() = assertFalse(spec().hasAnyOverride)

    @Test fun `ThemeSpec hasColors only for light or dark`() {
        assertTrue(ThemeSpec(light = ColorRolesSpec(accent = "#3D5AFE")).hasColors)
        assertFalse(ThemeSpec(cornerRadiusDp = 16).hasColors)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.model.UiPackSpecThemeTest"`
Expected: FAIL — `ThemeSpec`/`ColorRolesSpec` and the `theme` field unknown.

- [ ] **Step 3: Implementation**

`ThemeSpec.kt`:
```kotlin
package com.komgareader.domain.model

/**
 * Full declarative theme descriptor of an external UI pack (Phase 2). **Primitives only** (hex strings,
 * Int, Boolean, Float) — no Compose/ui-api types, so `domain`/`data` stay pure. Translation into
 * ColorScheme/Shapes/Typo happens only in `:app` (`UiPackSpec.toUiPackOrNull`). Each section optional.
 */
data class ThemeSpec(
    val light: ColorRolesSpec? = null,
    val dark: ColorRolesSpec? = null,
    val cornerRadiusDp: Int? = null,
    val elevation: Boolean? = null,
    val typography: TypoSpec? = null,
) {
    /** true when at least one color mode is delivered (otherwise the theme color layer is empty). */
    val hasColors: Boolean get() = light != null || dark != null
}

/** The eight color roles a pack may set per mode (exactly the ones the in-tree AuroraPack sets).
 *  All as `#RRGGBB` hex strings, all optional (missing → host default of the mode). `navDock` = bottom-nav surface. */
data class ColorRolesSpec(
    val background: String? = null,
    val surface: String? = null,
    val navDock: String? = null,
    val accent: String? = null,
    val onAccent: String? = null,
    val onBackground: String? = null,
    val onSurfaceVariant: String? = null,
    val outline: String? = null,
)

/** Typo tuning as data: font weights (100..900) + headline tracking in em. No font files (YAGNI). */
data class TypoSpec(
    val headlineWeight: Int? = null,
    val titleWeight: Int? = null,
    val headlineTrackingEm: Float? = null,
)
```

In `UiPackSpec.kt`: add field + extend hasAnyOverride:
```kotlin
data class UiPackSpec(
    val packageName: String,
    val displayName: String,
    val abiVersion: Int,
    val navStyle: String? = null,
    val iconRemap: Map<String, String> = emptyMap(),
    val accentHex: String? = null,
    val cornerRadiusDp: Int? = null,
    val theme: ThemeSpec? = null,
) {
    val hasAnyOverride: Boolean
        get() = navStyle != null || iconRemap.isNotEmpty() || accentHex != null ||
            cornerRadiusDp != null || theme != null
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.model.UiPackSpecThemeTest"`
Expected: PASS. Also `./gradlew :domain:test` (full domain suite) green.

- [ ] **Step 5: Commit**
```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/ThemeSpec.kt domain/src/main/kotlin/com/komgareader/domain/model/UiPackSpec.kt domain/src/test/kotlin/com/komgareader/domain/model/UiPackSpecThemeTest.kt
git commit -m "feat(ui-pack): domain ThemeSpec — full theme descriptor as primitives"
```

---

## Task 2: data — parseUiPackSpec reads the theme section

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/plugin/UiPackParser.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/plugin/UiPackParserThemeTest.kt`

> READ `UiPackParser.kt` + the existing `UiPackParserTest.kt` first, to match style/helpers. The existing `accentHex`/`cornerRadiusDp` parses stay (legacy packs). New: a `theme` object with `light`/`dark`/`elevation`/`typography` → `ThemeSpec` (only set when `light` or `dark` is present).

- [ ] **Step 1: Write the failing test**
```kotlin
package com.komgareader.data.plugin

import com.komgareader.domain.model.UiPackSpec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class UiPackParserThemeTest {
    private fun parse(json: String): UiPackSpec? = parseUiPackSpec(json, "pkg", "Name", manifestAbi = 2)

    @Test fun `full theme-sektion light+dark+typo`() {
        val s = parse(
            """{"abiVersion":2,"theme":{"cornerRadius":16,"elevation":true,
               "typography":{"headlineWeight":700,"headlineTrackingEm":-0.02},
               "light":{"background":"#CDD1D9","navDock":"#959CAA","accent":"#3D5AFE"},
               "dark":{"background":"#15171C","surface":"#1C1F26","accent":"#3D5AFE"}}}""",
        )!!
        assertEquals("#CDD1D9", s.theme!!.light!!.background)
        assertEquals("#959CAA", s.theme!!.light!!.navDock)
        assertEquals("#15171C", s.theme!!.dark!!.background)
        assertEquals(16, s.theme!!.cornerRadiusDp)
        assertEquals(true, s.theme!!.elevation)
        assertEquals(700, s.theme!!.typography!!.headlineWeight)
        assertEquals(-0.02f, s.theme!!.typography!!.headlineTrackingEm)
    }

    @Test fun `only dark - light stays null`() {
        val s = parse("""{"abiVersion":2,"theme":{"dark":{"background":"#15171C"}}}""")!!
        assertNull(s.theme!!.light)
        assertEquals("#15171C", s.theme!!.dark!!.background)
    }

    @Test fun `legacy flat - theme stays null, accent set`() {
        val s = parse("""{"abiVersion":2,"theme":{"accent":"#3D5AFE","cornerRadius":4}}""")!!
        assertNull(s.theme)
        assertEquals("#3D5AFE", s.accentHex)
        assertEquals(4, s.cornerRadiusDp)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.UiPackParserThemeTest"`
Expected: FAIL — `theme` not parsed yet (`s.theme` is null in test 1).

- [ ] **Step 3: Implementation**

In `parseUiPackSpec`, after the existing `theme` block (which reads `accentHex`/`cornerRadiusDp`), add the full section. Helpers for roles + typo, then build `ThemeSpec` only when `light`/`dark` is present:
```kotlin
// (existing: accentHex + cornerRadiusDp from `theme` — stays for legacy packs.)

val themeSpec = theme?.let { t ->
    fun roles(key: String): ColorRolesSpec? = t.optJSONObject(key)?.let { o ->
        ColorRolesSpec(
            background = o.optString("background").takeIf { it.isNotBlank() },
            surface = o.optString("surface").takeIf { it.isNotBlank() },
            navDock = o.optString("navDock").takeIf { it.isNotBlank() },
            accent = o.optString("accent").takeIf { it.isNotBlank() },
            onAccent = o.optString("onAccent").takeIf { it.isNotBlank() },
            onBackground = o.optString("onBackground").takeIf { it.isNotBlank() },
            onSurfaceVariant = o.optString("onSurfaceVariant").takeIf { it.isNotBlank() },
            outline = o.optString("outline").takeIf { it.isNotBlank() },
        )
    }
    val light = roles("light"); val dark = roles("dark")
    if (light == null && dark == null) {
        null // pure legacy/empty pack → no ThemeSpec
    } else {
        val typo = t.optJSONObject("typography")?.let { p ->
            TypoSpec(
                headlineWeight = p.optInt("headlineWeight", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
                titleWeight = p.optInt("titleWeight", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
                headlineTrackingEm = if (p.has("headlineTrackingEm")) p.optDouble("headlineTrackingEm").toFloat() else null,
            )
        }
        ThemeSpec(
            light = light, dark = dark,
            cornerRadiusDp = cornerRadiusDp, // same value as the legacy knob
            elevation = if (t.has("elevation")) t.optBoolean("elevation") else null,
            typography = typo,
        )
    }
}
```
And add `theme = themeSpec` to the `UiPackSpec(...)` constructor. Imports: `com.komgareader.domain.model.{ThemeSpec, ColorRolesSpec, TypoSpec}`.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.UiPackParserThemeTest"`
Expected: PASS. Also the existing `UiPackParserTest` stays green: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.UiPackParserTest"`.

- [ ] **Step 5: Commit**
```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/UiPackParser.kt data/src/test/kotlin/com/komgareader/data/plugin/UiPackParserThemeTest.kt
git commit -m "feat(ui-pack): parseUiPackSpec reads the full theme section (light/dark/typo)"
```

---

## Task 3: app — toUiPackOrNull (runtime UiPack from data)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/pack/UiPackTheme.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/pack/UiPackThemeTest.kt`

> `UiPack` (ui-api) = `id`, `colorScheme(dark)`, `designTokens(dark)`, `shapes`, `typography`. Hex via the existing `parseHexColor` (in `UiPackApply.kt`, same package). **A missing mode mirrors the other** (deterministic, documented; single-mode packs at least render). A missing individual role → Material default of the mode.

- [ ] **Step 1: Write the failing test**
```kotlin
package com.komgareader.app.ui.pack

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.komgareader.domain.model.ColorRolesSpec
import com.komgareader.domain.model.ThemeSpec
import com.komgareader.domain.model.UiPackSpec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiPackThemeTest {
    private fun spec(theme: ThemeSpec?) =
        UiPackSpec("p", "Aurora", 2, theme = theme)

    @Test fun `no theme - null`() {
        assertNull(spec(null).toUiPackOrNull())
        assertNull(spec(ThemeSpec(cornerRadiusDp = 16)).toUiPackOrNull()) // no colors
    }

    @Test fun `full pack builds ColorScheme + Shapes + Tokens`() {
        val pack = spec(
            ThemeSpec(
                dark = ColorRolesSpec(background = "#15171C", surface = "#1C1F26", navDock = "#1C1F26", accent = "#3D5AFE", onAccent = "#FFFFFF"),
                light = ColorRolesSpec(background = "#CDD1D9", navDock = "#959CAA", accent = "#3D5AFE"),
                cornerRadiusDp = 16, elevation = true,
            ),
        ).toUiPackOrNull()!!
        val csD = pack.colorScheme(dark = true)
        assertEquals(Color(0xFF15171C), csD.background)
        assertEquals(Color(0xFF1C1F26), csD.surface)
        assertEquals(Color(0xFF1C1F26), csD.surfaceVariant) // navDock → surfaceVariant
        assertEquals(Color(0xFF3D5AFE), csD.primary)        // accent → primary
        assertEquals(Color(0xFF959CAA), pack.colorScheme(dark = false).surfaceVariant)
        assertEquals(RoundedCornerShape(16.dp), pack.shapes.medium)
        val t = pack.designTokens(dark = true)
        assertEquals(Color(0xFF3D5AFE), t.accent)
        assertEquals(16.dp, t.cornerRadius)
        assertTrue(t.usesShadows)
    }

    @Test fun `dark-only spec mirrors into light`() {
        val pack = spec(ThemeSpec(dark = ColorRolesSpec(background = "#15171C", accent = "#3D5AFE"))).toUiPackOrNull()!!
        assertEquals(Color(0xFF15171C), pack.colorScheme(dark = false).background) // light mirrors dark
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.pack.UiPackThemeTest"`
Expected: FAIL — `toUiPackOrNull` unknown.

- [ ] **Step 3: Implementation**

`UiPackTheme.kt`:
```kotlin
package com.komgareader.app.ui.pack

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.komgareader.domain.model.ColorRolesSpec
import com.komgareader.domain.model.ThemeSpec
import com.komgareader.domain.model.UiPackSpec
import com.komgareader.ui.theme.DesignTokens
import com.komgareader.ui.theme.UiPack

/**
 * Translates the declarative [ThemeSpec] (domain, primitives) into a runtime [UiPack] — **only here in `:app`**
 * (domain/data stay Compose-free). `null` when the pack delivers no color section (then the
 * `tokenOverride` path still applies for pure accent/cornerRadius packs). Missing mode mirrors the other; missing
 * individual role stays Material default. E-Ink gate (pack only on LCD) lives host-side in `KomgaReaderTheme`.
 */
fun UiPackSpec.toUiPackOrNull(): UiPack? {
    val t = theme?.takeIf { it.hasColors } ?: return null
    val darkRoles = t.dark ?: t.light!!   // mirror
    val lightRoles = t.light ?: t.dark!!  // mirror
    val radius = (t.cornerRadiusDp ?: 16).coerceIn(0, 32).dp
    val shadows = t.elevation ?: true
    val shapes = Shapes(
        small = RoundedCornerShape((radius.value - 4).coerceAtLeast(0f).dp),
        medium = RoundedCornerShape(radius),
        large = RoundedCornerShape((radius.value + 4).dp),
    )
    val typography = buildTypography(t)
    return object : UiPack {
        override val id = "external:$packageName"
        override fun colorScheme(dark: Boolean) = schemeOf(if (dark) darkRoles else lightRoles, dark)
        override fun designTokens(dark: Boolean): DesignTokens {
            val roles = if (dark) darkRoles else lightRoles
            return DesignTokens(
                accent = roles.accent.hexOr(Color(0xFF3D5AFE)),
                onAccent = roles.onAccent.hexOr(Color.White),
                usesShadows = shadows,
                cardElevation = if (shadows) 3.dp else 0.dp,
                cornerRadius = radius,
            )
        }
        override val shapes = shapes
        override val typography = typography
    }
}

private fun schemeOf(r: ColorRolesSpec, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val accent = r.accent.hexOr(base.primary)
    val onAccent = r.onAccent.hexOr(base.onPrimary)
    val onBg = r.onBackground.hexOr(base.onBackground)
    return base.copy(
        primary = accent, onPrimary = onAccent,
        background = r.background.hexOr(base.background), onBackground = onBg,
        surface = r.surface.hexOr(r.background.hexOr(base.surface)), onSurface = onBg,
        surfaceVariant = r.navDock.hexOr(base.surfaceVariant),
        onSurfaceVariant = r.onSurfaceVariant.hexOr(base.onSurfaceVariant),
        outline = r.outline.hexOr(base.outline),
    )
}

private fun buildTypography(t: ThemeSpec): Typography {
    val base = Typography()
    val hw = t.typography?.headlineWeight?.let { FontWeight(it.coerceIn(100, 900)) }
    val tw = t.typography?.titleWeight?.let { FontWeight(it.coerceIn(100, 900)) }
    val track = t.typography?.headlineTrackingEm
    return base.copy(
        headlineSmall = base.headlineSmall.copy(
            fontWeight = hw ?: base.headlineSmall.fontWeight,
            letterSpacing = track?.let { (it * 16).sp } ?: base.headlineSmall.letterSpacing,
        ),
        titleLarge = base.titleLarge.copy(fontWeight = tw ?: base.titleLarge.fontWeight),
    )
}

/** Parses `#RRGGBB` via the existing [parseHexColor]; on null/invalid the [fallback]. */
private fun String?.hexOr(fallback: Color): Color = this?.let(::parseHexColor) ?: fallback
```
> `parseHexColor` is `internal`/same package in `UiPackApply.kt` — if `private`, raise it to `internal` there (1 word) and mention it in the commit.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.pack.UiPackThemeTest"`
Expected: PASS.

- [ ] **Step 5: Commit**
```bash
git add app/src/main/kotlin/com/komgareader/app/ui/pack/UiPackTheme.kt app/src/test/kotlin/com/komgareader/app/ui/pack/UiPackThemeTest.kt app/src/main/kotlin/com/komgareader/app/ui/pack/UiPackApply.kt
git commit -m "feat(ui-pack): toUiPackOrNull — runtime UiPack from declarative ThemeSpec"
```

---

## Task 4: Host application (KomgaReaderTheme + MainActivity)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/theme/Theme.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt`

> Wiring; verified via emulator (Task 7). No new unit test (the construction logic is Task 3, the gate is a trivial `if` line).

- [ ] **Step 1: KomgaReaderTheme — externalPack parameter + gate**

In `Theme.kt`: add the parameter and replace the pack:
```kotlin
fun KomgaReaderTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    slotPack: UiSlotPack = UiSlotPack(),
    tokenOverride: TokenOverride? = null,
    externalPack: UiPack? = null,
    content: @Composable () -> Unit,
) {
```
And the pack resolution (~line 37):
```kotlin
val devicePack = UiPackRegistry.forBehavior(behavior)
// External full theme pack (Phase 2) replaces the device-class pack — ONLY when the device class
// allows color (mono/Kaleido E-Ink ignore it → stay B/W). Invariant-neutral parts (radius/typo) would
// only come via this path anyway, so all or nothing.
val pack = if (behavior.allowsAccentColor) externalPack ?: devicePack else devicePack
```
Add import `com.komgareader.ui.theme.UiPack`. The existing `tokenOverride` block (patches `pack.designTokens(dark)`) stays unchanged — for pure accent/cornerRadius packs (whose `externalPack` is null).

- [ ] **Step 2: MainActivity — externalPack from the active spec**

Next to the existing `tokenOverride` (≈ line 127):
```kotlin
val externalPack = remember(activeUiPack) { activeUiPack?.toUiPackOrNull() }
```
and pass it to the call:
```kotlin
KomgaReaderTheme(themeMode = themeMode, slotPack = slotPack, tokenOverride = tokenOverride, externalPack = externalPack) {
```
Imports: `com.komgareader.app.ui.pack.toUiPackOrNull`. (`activeUiPack` is the already resolved `UiPackSpec?`.)

- [ ] **Step 3: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**
```bash
git add app/src/main/kotlin/com/komgareader/app/ui/theme/Theme.kt app/src/main/kotlin/com/komgareader/app/MainActivity.kt
git commit -m "feat(ui-pack): host applies external full theme pack (E-Ink gated)"
```

---

## Task 5: Docs — docs/ui-packs/

**Files:**
- Create: `docs/ui-packs/README.md`

> Mandatory deliverable. Audience: agents + humans, with a complete example + walkthrough.

- [ ] **Step 1: Write the README** with these sections:
  1. **What a UI pack is** (data-only APK, no code, declarative; what is NOT possible: no Compose, no font files, E-Ink ignores colors).
  2. **Manifest** (verbatim block: `DATA_CATEGORY=UI_PACK`, `DATA_ASSET=ui_pack.json`, `ABI_VERSION=2`, `android:hasCode="false"`).
  3. **Schema reference** — table per section/field: `shell.navStyle` (BOTTOM_BAR/DRAWER/FLOATING_NAV), `icons` (IconKey→IconKey), `theme` (cornerRadius/elevation/typography + light/dark with the 8 roles background/surface/navDock/accent/onAccent/onBackground/onSurfaceVariant/outline). Default behavior per "missing".
  4. **Complete Aurora example** `ui_pack.json` (exactly the one from Task 6).
  5. **Walkthrough** "How to build a UI pack": create module (template `plugin/komga-ui-pack-sample`), asset, `./gradlew assembleDebug`, fingerprint (`keytool`/`apksigner`), repo entry, install via the in-app repo browser, activate in the "UI pack" picker (Appearance).
  6. **E-Ink note** (accent/color only in smartphone mode; shapes/typo/navStyle always).

- [ ] **Step 2: KDoc** on `ThemeSpec`/`ColorRolesSpec` (domain), `parseUiPackSpec` (new fields), `toUiPackOrNull` (already set in Tasks 1–3 — here just check that they name the schema).

- [ ] **Step 3: Commit**
```bash
git add docs/ui-packs/README.md
git commit -m "docs(ui-pack): schema reference + Aurora example + pack-build walkthrough"
```

---

## Task 6: External Aurora data APK + repo entry

**Files:**
- Create: `plugin/komga-ui-pack-aurora/` (module, template `plugin/komga-ui-pack-sample/`)
- Modify: `~/Documents/Projekte/KomgaReaderPlugins/repo.json` (distribution repo, separate git repo)

> `plugin/` is **gitignored** in the app repo (separate repo) — so **nothing is committed in the app repo** here; only the distribution repo gets a commit. The 1→3 proof.

- [ ] **Step 1: Create the module** — copy `plugin/komga-ui-pack-sample/` as a template to `plugin/komga-ui-pack-aurora/`. Change: `namespace`/`applicationId` = `com.komgareader.uipack.aurora`, `android:label="Aurora — Modern Mobile"`.

- [ ] **Step 2: Asset** `plugin/komga-ui-pack-aurora/app/src/main/assets/ui_pack.json`:
```json
{
  "abiVersion": 2,
  "shell": { "navStyle": "FLOATING_NAV" },
  "theme": {
    "cornerRadius": 16,
    "elevation": true,
    "typography": { "headlineWeight": 700, "titleWeight": 700, "headlineTrackingEm": -0.02 },
    "light": {
      "background": "#CDD1D9", "surface": "#C3C8D1", "navDock": "#959CAA",
      "accent": "#3D5AFE", "onAccent": "#FFFFFF",
      "onBackground": "#1A1D24", "onSurfaceVariant": "#3F4450", "outline": "#B1B7C2"
    },
    "dark": {
      "background": "#15171C", "surface": "#1C1F26", "navDock": "#1C1F26",
      "accent": "#3D5AFE", "onAccent": "#FFFFFF",
      "onBackground": "#E9EAEE", "onSurfaceVariant": "#9296A0", "outline": "#2E313A"
    }
  }
}
```

- [ ] **Step 3: Build + fingerprint**

Run (in the plugin module): `cd plugin/komga-ui-pack-aurora && ./gradlew assembleDebug`
Then cert SHA-256: `apksigner verify --print-certs app/build/outputs/apk/debug/app-debug.apk | grep -i "SHA-256"` (or `keytool -printcert -jarfile ...`). Note the fingerprint (debug keystore → identical to the other plugins; cross-check against the `repo.json` of the existing entries).

- [ ] **Step 4: Into the distribution repo** — copy the APK to `~/Documents/Projekte/KomgaReaderPlugins/plugins/komga-ui-pack-aurora-0.1.0.apk`, entry in `repo.json`:
```json
{ "packageName": "com.komgareader.uipack.aurora", "name": "Aurora — Modern Mobile", "description": "Modern mobile look (dark+light, cobalt) as a declarative UI pack", "type": "ui_pack", "abiVersion": 2, "versionCode": 1, "versionName": "0.1.0", "apkUrl": "plugins/komga-ui-pack-aurora-0.1.0.apk", "fingerprint": "<from step 3>" }
```
Commit in the distribution repo: `git -C ~/Documents/Projekte/KomgaReaderPlugins add -A && git -C ~/Documents/Projekte/KomgaReaderPlugins commit -m "feat: Aurora UI pack (ui_pack, ABI 2)"`.

- [ ] **Step 5:** No app-repo commit (plugin/ gitignored). Note in the task log that only the distribution repo changed.

---

## Task 7: Tests + emulator E2E

**Files:** none (verification).

- [ ] **Step 1: Full unit suite**

Run: `./gradlew :domain:test :data:testDebugUnitTest :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 2: Install app + Aurora APK**

`./gradlew :app:assembleDebug` → `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
Install the Aurora data APK: `adb install -r plugin/komga-ui-pack-aurora/app/build/outputs/apk/debug/app-debug.apk`.

- [ ] **Step 3: Activate the pack + check the look (smartphone mode)**

Smartphone mode + set the Aurora **data** pack active (picker "UI pack" in Appearance; or directly via DB: `adb shell "run-as com.komgareader.app sqlite3 databases/komga-reader.db \"INSERT OR REPLACE INTO settings(key,value) VALUES('display_mode','SMARTPHONE'),('active_ui_pack','com.komgareader.uipack.aurora');\""`, restart the app). Expected: **identical Aurora look** to the in-tree pack (dark+light) — slate/deeper-grey, cobalt, floating nav, card tiles. Screenshot dark + light.

- [ ] **Step 4: E-Ink regression** — `display_mode=EINK`: the external color pack is ignored (mono B/W, default look). Screenshot.

- [ ] **Step 5:** Reset settings cleanly (`active_ui_pack=''`, `display_mode=EINK`). Commit only if verification required fixes.

---

## Task 8: docs-match-code

**Files:**
- Modify: `.claude/rules/architecture-seams.md`, `.claude/rules/big-picture-and-goals.md`

- [ ] **Step 1:** Add one concise current-state paragraph each (date 2026-06-13): the `ui_pack.json` `theme` now carries the **full look as data** (light/dark roles + radius/elevation/typo); `ThemeSpec` (domain, primitives) → `parseUiPackSpec` (data) → `toUiPackOrNull` (app, runtime `UiPack`) → `KomgaReaderTheme` replaces the device-class pack **host-gated** (`allowsAccentColor`). The external Aurora data APK reproduces the in-tree look (1→3 proof). The **L2 "theme = only accent/cornerRadius"** statement is thereby obsolete — update that spot. "Phase 2 remains goal" → "Phase 2 built".

- [ ] **Step 2: Commit**
```bash
git add .claude/rules/architecture-seams.md .claude/rules/big-picture-and-goals.md
git commit -m "docs(ui-pack): docs-match-code — declarative full theme (Phase 2, current state)"
```

---

## Self-Review (by the plan author)

**Spec coverage:** §2 schema → Task 1 (domain) + 2 (parse). §3 purity → Task 1/2/3 (domain/data/app cut). §4 host → Task 4. §5 docs → Task 5. §6 external APK → Task 6. §7 tests → Tasks 1–3 (unit) + 7 (E2E). docs-match-code → Task 8. §8 YAGNI preserved (no navRadius, no fonts, only 8 roles). §9 detail points resolved: Material roles derived from `base.copy` (conservative) + `externalPack` as a new parameter.

**Placeholders:** none — every code step carries complete code.

**Type consistency:** `ThemeSpec`/`ColorRolesSpec`/`TypoSpec`/`UiPackSpec.theme`/`toUiPackOrNull`/`externalPack`/`parseHexColor` identically throughout. `navDock`→`surfaceVariant` mapping consistent in Task 3 (converter) and Task 6 (example), and `FloatingNavBar` reads `surfaceVariant` (Phase 1) — so the pack's `navDock` hits the nav surface.

**Open verification points (during the build):** `parseHexColor` visibility (Task 3, if needed `internal`); exact `activeUiPack` symbol in MainActivity; debug-keystore fingerprint (Task 6, cross-check against existing repo.json entries).
```
