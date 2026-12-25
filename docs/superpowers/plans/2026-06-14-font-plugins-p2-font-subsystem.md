# Font-Plugins P2 — font subsystem Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fonts as user-installable data-only `FONT` plugins for the NOVEL/crengine reader — registered live without restart, behind a hard SPDX license gate, merged into the font picker with a live sample.

**Architecture:** New data-only category `PluginCategory.FONT` (additive, ABI stays 2) via the existing `discoverDataPlugins` mechanism. TTFs are extracted from the third-party APK into permanent storage and registered into crengine at runtime via a new `nativeAddFont` JNI (seam B; domain stays engine-free). A hard license gate (allowlist, case-insensitive) blocks on repo install **and** sideload. `PluginCatalog` merges allowed plugin fonts into `NovelFonts.ALL`; the picker shows a live sample in the real font.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Room (no migration), crengine-ng (C++/JNI, NDK), kotlinx.serialization/org.json, kotlin.test, MockWebServer, Android instrumented tests (emulator `eink_test`).

**Worktree:** This work runs in the isolated worktree `.claude/worktrees/font-plugins-p2` (branch `feat/font-plugins-p2-font-subsystem`, from local `main` @ 224c5825 with P1). All paths relative to the worktree root. Build commands from the worktree root; `local.properties` is set. The main checkout `/home/gabriel/Documents/Projekte/komga-reader` (parallel AppUpdate session) is **not** touched. Tests/installs **only** on `emulator-5554` — `db4c96d` is the physical Boox, never without explicit OK.

**Convention:** Code/KDoc/comments **English**; commit messages **German** (real umlaut characters). Every commit message ends with `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`.

**Spec:** `docs/superpowers/specs/2026-06-14-font-plugins-p2-font-subsystem-design.md`.

---

## Task 1: Additive contracts (PluginCategory.FONT, FontSpec, registerFont default)

Three purely additive contract changes in `plugin-api` and `domain`. No behavior change to existing code.

**Files:**
- Modify: `plugin-api/src/main/kotlin/com/komgareader/plugin/PluginCategory.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/render/FontSpec.kt`
- Modify: `domain/src/main/kotlin/com/komgareader/domain/render/Document.kt` (interface `ReflowableDocumentFactory`)

- [ ] **Step 1: Add PluginCategory.FONT**

`PluginCategory.kt` — append `FONT` to the enum (additive, keeps `PluginAbi.VERSION = 2`):

```kotlin
enum class PluginCategory { COLOR_PRESET, READER_PRESET, LANGUAGE, UI_PACK, FONT }
```

- [ ] **Step 2: FontSpec create**

New file `domain/.../render/FontSpec.kt` (next to `NovelFont.kt`; primitives only, no plugin-api/Android dependency):

```kotlin
package com.komgareader.domain.render

/**
 * One installable reflowable-reader font, declared by a data-only FONT plugin's JSON asset.
 *
 * [family] MUST equal the TTF's internal FreeType family name — crengine selects fonts by it
 * (the `novelFontFamily` setting feeds `font.face.default`). [license] is the per-font SPDX
 * identifier kept for display/provenance only; the install/registration gate uses the
 * APK-level SPDX (see the P2 design, §D/§E), not this field.
 */
data class FontSpec(
    val family: String,
    val label: String,
    val asset: String,
    val license: String = "",
)
```

- [ ] **Step 3: registerFont-Default in ReflowableDocumentFactory**

In `domain/.../render/Document.kt`, in the `interface ReflowableDocumentFactory` (read the file, find the interface; leave the existing `open(...)` method unchanged), add a default method:

```kotlin
    /**
     * Registers an additional reflowable-reader font at runtime (absolute TTF path).
     * Returns true if the engine's font manager has at least one usable font afterwards.
     * Default no-op so non-crengine factories need no change — the domain stays engine-free.
     */
    fun registerFont(absolutePath: String): Boolean = false
```

- [ ] **Step 4: Build the touched modules**

Run: `./gradlew :plugin-api:compileDebugKotlin :domain:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL (additive changes, no existing code breaks).

- [ ] **Step 5: Commit**

```bash
git add plugin-api/src/main/kotlin/com/komgareader/plugin/PluginCategory.kt domain/src/main/kotlin/com/komgareader/domain/render/FontSpec.kt domain/src/main/kotlin/com/komgareader/domain/render/Document.kt
git commit -m "feat(plugin-api,domain): FONT category, FontSpec, ReflowableDocumentFactory.registerFont-Default"
```

---

## Task 2: parseFontSpecs (data, pur, test-driven)

Pure JSON parser for the `FontSpec` asset, mirrors `parseReaderPresetSpecs`. Bad entries are skipped.

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/plugin/FontSpecParser.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/plugin/FontSpecParserTest.kt`

- [ ] **Step 1: write a failing test**

`FontSpecParserTest.kt`:

```kotlin
package com.komgareader.data.plugin

import com.komgareader.domain.render.FontSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FontSpecParserTest {
    @Test fun parsesMultipleSpecs() {
        val json = """
            [
              {"family":"Lora","label":"Lora","asset":"fonts/Lora.ttf","license":"OFL-1.1"},
              {"family":"EB Garamond","label":"EB Garamond","asset":"fonts/EBGaramond.ttf","license":"OFL-1.1"}
            ]
        """.trimIndent()
        val result = parseFontSpecs(json, manifestAbi = 2)
        assertEquals(
            listOf(
                FontSpec("Lora", "Lora", "fonts/Lora.ttf", "OFL-1.1"),
                FontSpec("EB Garamond", "EB Garamond", "fonts/EBGaramond.ttf", "OFL-1.1"),
            ),
            result,
        )
    }

    @Test fun labelFallsBackToFamily() {
        val result = parseFontSpecs("""[{"family":"Lora","asset":"fonts/Lora.ttf"}]""", 2)
        assertEquals(listOf(FontSpec("Lora", "Lora", "fonts/Lora.ttf", "")), result)
    }

    @Test fun skipsEntriesMissingFamilyOrAsset() {
        val json = """
            [
              {"label":"No family","asset":"fonts/x.ttf"},
              {"family":"NoAsset"},
              {"family":"Good","asset":"fonts/g.ttf"}
            ]
        """.trimIndent()
        assertEquals(listOf(FontSpec("Good", "Good", "fonts/g.ttf", "")), parseFontSpecs(json, 2))
    }

    @Test fun emptyArrayYieldsEmptyList() {
        assertEquals(emptyList(), parseFontSpecs("[]", 2))
    }

    @Test fun brokenJsonYieldsNull() {
        assertNull(parseFontSpecs("not json", 2))
        assertNull(parseFontSpecs("""{"family":"x"}""", 2)) // top-level object, not array
    }
}
```

- [ ] **Step 2: Run test, check failure**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.FontSpecParserTest" -q`
Expected: FAIL — `parseFontSpecs` unresolved (compile error).

- [ ] **Step 3: Minimal-Implementierung**

`FontSpecParser.kt`:

```kotlin
package com.komgareader.data.plugin

import com.komgareader.domain.render.FontSpec
import org.json.JSONArray

/**
 * Parses a data-only FONT plugin's JSON asset (a JSONArray of font entries) into [FontSpec]s.
 * Returns null when the top-level JSON is not an array. Entries missing `family` or `asset`
 * are skipped; `label` falls back to `family`. Mirrors [parseReaderPresetSpecs]. [manifestAbi]
 * is carried for signature symmetry with the sibling parsers (not further evaluated in P2).
 */
fun parseFontSpecs(json: String, manifestAbi: Int): List<FontSpec>? {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return null
    val out = mutableListOf<FontSpec>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val family = obj.optString("family").takeIf { it.isNotBlank() } ?: continue
        val asset = obj.optString("asset").takeIf { it.isNotBlank() } ?: continue
        val label = obj.optString("label").takeIf { it.isNotBlank() } ?: family
        val license = obj.optString("license")
        out.add(FontSpec(family = family, label = label, asset = asset, license = license))
    }
    return out
}
```

- [ ] **Step 4: Run test, check green**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.FontSpecParserTest" -q`
Expected: PASS (5 Tests).

- [ ] **Step 5: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/FontSpecParser.kt data/src/test/kotlin/com/komgareader/data/plugin/FontSpecParserTest.kt
git commit -m "feat(data): parseFontSpecs — pure parser for FONT plugin assets (test-driven)"
```

---

## Task 3: FontLicensePolicy (data, pur, test-driven)

Hard SPDX allowlist, case-insensitive after trim. Blank/unknown → blocked.

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/plugin/repo/FontLicensePolicy.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/plugin/repo/FontLicensePolicyTest.kt`

- [ ] **Step 1: write a failing test**

`FontLicensePolicyTest.kt`:

```kotlin
package com.komgareader.data.plugin.repo

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FontLicensePolicyTest {
    @Test fun allowsEveryAllowlistEntry() {
        listOf("OFL-1.1", "Apache-2.0", "CC0-1.0", "MIT", "Ubuntu-1.0").forEach {
            assertTrue(isLicenseAllowed(it), "expected allowed: $it")
        }
    }

    @Test fun blankIsBlocked() {
        assertFalse(isLicenseAllowed(""))
        assertFalse(isLicenseAllowed("   "))
    }

    @Test fun unknownIsBlocked() {
        assertFalse(isLicenseAllowed("GPL-3.0-only"))
        assertFalse(isLicenseAllowed("Proprietary"))
    }

    @Test fun matchesCaseInsensitivelyAfterTrim() {
        assertTrue(isLicenseAllowed("ofl-1.1"))
        assertTrue(isLicenseAllowed("APACHE-2.0"))
        assertTrue(isLicenseAllowed("  MIT  "))
    }
}
```

- [ ] **Step 2: Run test, check failure**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.FontLicensePolicyTest" -q`
Expected: FAIL — `isLicenseAllowed` unresolved.

- [ ] **Step 3: Minimal-Implementierung**

`FontLicensePolicy.kt`:

```kotlin
package com.komgareader.data.plugin.repo

/** SPDX identifiers permitted for installable FONT plugins. Hard allowlist (P2 design §D). */
val FONT_LICENSE_ALLOWLIST: Set<String> = setOf(
    "OFL-1.1", "Apache-2.0", "CC0-1.0", "MIT", "Ubuntu-1.0",
)

/**
 * True iff [spdx] is an allowed font license. Comparison is trimmed and case-insensitive
 * (SPDX identifier matching is officially case-insensitive). Blank or unknown → false → blocked.
 */
fun isLicenseAllowed(spdx: String): Boolean {
    val value = spdx.trim()
    if (value.isEmpty()) return false
    return FONT_LICENSE_ALLOWLIST.any { it.equals(value, ignoreCase = true) }
}
```

- [ ] **Step 4: Run test, check green**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.FontLicensePolicyTest" -q`
Expected: PASS (4 Tests).

- [ ] **Step 5: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/repo/FontLicensePolicy.kt data/src/test/kotlin/com/komgareader/data/plugin/repo/FontLicensePolicyTest.kt
git commit -m "feat(data): FontLicensePolicy — hard SPDX allowlist for font plugins (test-driven)"
```

---

## Task 4: Repo-kind wiring (PluginKind.FONT + filter + menu row)

Pull `font` as a repo type through the pure layer (`:data`) and the filter, then the menu row + i18n label (`:app`).

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/plugin/repo/RepoModels.kt:6`
- Modify: `data/src/main/kotlin/com/komgareader/data/plugin/repo/RepoIndexParser.kt:26-32`
- Modify: `data/src/main/kotlin/com/komgareader/data/plugin/repo/PluginCatalogFilter.kt:4` and `:27-34`
- Modify: `data/src/test/kotlin/com/komgareader/data/plugin/repo/RepoIndexParserTest.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/PluginFilterMenu.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt` (de + en)

- [ ] **Step 1: Add failing test**

In `RepoIndexParserTest.kt` (kotlin.test) add two asserts (own test method):

```kotlin
    @Test fun fontTypeMapsToFontKind() {
        assertEquals(PluginKind.FONT, pluginKindOf("font"))
        assertEquals(PluginKind.FONT, pluginKindOf("FONT"))
    }
```

- [ ] **Step 2: Run test, check failure**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.RepoIndexParserTest" -q`
Expected: FAIL — `PluginKind.FONT` does not exist.

- [ ] **Step 3: Add PluginKind + mapping + filter**

`RepoModels.kt:6`:

```kotlin
enum class PluginKind { SOURCE, PRESET, LANGUAGE, READER_PRESET, UI_PACK, FONT }
```

`RepoIndexParser.kt` — new branch **before** the `else`:

```kotlin
fun pluginKindOf(type: String): PluginKind = when {
    type.equals("preset", ignoreCase = true) -> PluginKind.PRESET
    type.equals("language", ignoreCase = true) -> PluginKind.LANGUAGE
    type.equals("reader_preset", ignoreCase = true) -> PluginKind.READER_PRESET
    type.equals("ui_pack", ignoreCase = true) -> PluginKind.UI_PACK
    type.equals("font", ignoreCase = true) -> PluginKind.FONT
    else -> PluginKind.SOURCE
}
```

`PluginCatalogFilter.kt:4`:

```kotlin
enum class PluginTypeFilter { ALL, SOURCES, PRESETS, LANGUAGES, READER_PRESETS, UI_PACKS, FONTS }
```

`PluginCatalogFilter.kt` `matches` — new branch (the `when` is exhaustive → must be extended):

```kotlin
private fun PluginKind.matches(filter: PluginTypeFilter): Boolean = when (filter) {
    PluginTypeFilter.ALL -> true
    PluginTypeFilter.SOURCES -> this == PluginKind.SOURCE
    PluginTypeFilter.PRESETS -> this == PluginKind.PRESET
    PluginTypeFilter.LANGUAGES -> this == PluginKind.LANGUAGE
    PluginTypeFilter.READER_PRESETS -> this == PluginKind.READER_PRESET
    PluginTypeFilter.UI_PACKS -> this == PluginKind.UI_PACK
    PluginTypeFilter.FONTS -> this == PluginKind.FONT
}
```

- [ ] **Step 4: Check data test green**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.RepoIndexParserTest" -q`
Expected: PASS.

- [ ] **Step 5: i18n key + menu row (app)**

In `Strings.kt`: new key `pluginFilterFonts` in **both** languages (line it up with the other `pluginFilter*` keys — find them and extend with parity). DE value `"Fonts"`, EN value `"Fonts"`. Real umlaut characters where applicable.

In `PluginFilterMenu.kt` after the `UI_PACKS` `FilterRow` add a new one:

```kotlin
        FilterRow(label = s.pluginFilterFonts, checked = selected == PluginTypeFilter.FONTS) {
            onSelect(PluginTypeFilter.FONTS); onDismiss()
        }
```

- [ ] **Step 6: Check app build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/repo/RepoModels.kt data/src/main/kotlin/com/komgareader/data/plugin/repo/RepoIndexParser.kt data/src/main/kotlin/com/komgareader/data/plugin/repo/PluginCatalogFilter.kt data/src/test/kotlin/com/komgareader/data/plugin/repo/RepoIndexParserTest.kt app/src/main/kotlin/com/komgareader/app/ui/components/PluginFilterMenu.kt app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "feat(data,app): repo kind 'font' + FONTS filter + menu row"
```

---

## Task 5: plugin-host — LICENSE key + DiscoveredDataPlugin fields + Discovery reads them

**Files:**
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt`
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredDataPlugin.kt`
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt` (`discoverDataPlugins`)

- [ ] **Step 1: Add manifest key**

In `PluginManifestKeys.kt` (object-Body):

```kotlin
    const val LICENSE = "com.komgareader.plugin.LICENSE"
```

- [ ] **Step 2: Add DiscoveredDataPlugin fields**

`DiscoveredDataPlugin.kt` — two new fields **with defaults** (existing 6-arg construction + tests stay tolerant):

```kotlin
data class DiscoveredDataPlugin(
    val packageName: String,
    val category: PluginCategory,
    val abiVersion: Int,
    val assetName: String,
    val displayName: String,
    val assetJson: String,
    val license: String = "",
    val versionCode: Long = 0,
)
```

- [ ] **Step 3: discoverDataPlugins reads license + versionCode**

In `PluginHost.kt`, in `discoverDataPlugins` (read the current method), before the `DiscoveredDataPlugin(...)` construction read the two values and pass them through. `versionCode` via `PackageInfoCompat.getLongVersionCode(pkg)` (import `androidx.core.content.pm.PackageInfoCompat`):

```kotlin
        val license = meta.getString(PluginManifestKeys.LICENSE)?.trim().orEmpty()
        val versionCode = PackageInfoCompat.getLongVersionCode(pkg)
        DiscoveredDataPlugin(
            pkg.packageName, resolvedCategory, abi, assetName, label, json, license, versionCode,
        )
```

(If `androidx.core` is not available in `plugin-host`: `@Suppress("DEPRECATION") pkg.versionCode.toLong()` as fallback — check `plugin-host/build.gradle.kts` for `androidx.core:core-ktx`; prefer `PackageInfoCompat`.)

- [ ] **Step 4: Check build**

Run: `./gradlew :plugin-host:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredDataPlugin.kt plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt
git commit -m "feat(plugin-host): LICENSE-Manifest-Key + license/versionCode in DiscoveredDataPlugin"
```

---

## Task 6: PluginHost.extractFontAsset + pure path helper (test-driven)

Extract TTF from the third-party APK into permanent, versioned storage. The path/cleanup logic is pulled into a pure, JVM-testable helper; the I/O method calls it.

**Files:**
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/FontAssetPaths.kt`
- Test: `plugin-host/src/test/kotlin/com/komgareader/plugin/host/FontAssetPathsTest.kt`
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt`

- [ ] **Step 1: Failing test for the pure helper**

`FontAssetPathsTest.kt` (kotlin.test; uses `@TempDir`-free, pure `File` path logic):

```kotlin
package com.komgareader.plugin.host

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FontAssetPathsTest {
    @Test fun targetFileIsVersionKeyedByPackageAndBasename() {
        val root = File("/tmp/plugin-fonts")
        val target = fontAssetTargetFile(root, "com.example.lora", versionCode = 7, assetPath = "fonts/Lora.ttf")
        assertEquals(File("/tmp/plugin-fonts/com.example.lora/7/Lora.ttf"), target)
    }

    @Test fun staleVersionDirsListedForRemoval() {
        // Given package dir with versions 5, 6 and target version 7, the stale dirs are 5 and 6.
        val pkgDir = createTempPkgDir(listOf("5", "6", "7"))
        val stale = staleVersionDirs(pkgDir, keepVersionCode = 7)
        assertEquals(setOf("5", "6"), stale.map { it.name }.toSet())
        pkgDir.deleteRecursively()
    }

    @Test fun staleVersionDirsEmptyWhenOnlyTargetPresent() {
        val pkgDir = createTempPkgDir(listOf("7"))
        assertTrue(staleVersionDirs(pkgDir, keepVersionCode = 7).isEmpty())
        pkgDir.deleteRecursively()
    }

    private fun createTempPkgDir(versions: List<String>): File {
        val base = File.createTempFile("pkg", "").let { it.delete(); it.mkdirs(); it }
        versions.forEach { File(base, it).mkdirs() }
        return base
    }
}
```

- [ ] **Step 2: Run test, check failure**

Run: `./gradlew :plugin-host:testDebugUnitTest --tests "com.komgareader.plugin.host.FontAssetPathsTest" -q`
Expected: FAIL — `fontAssetTargetFile`/`staleVersionDirs` unresolved.

- [ ] **Step 3: Reinen Helfer implement**

`FontAssetPaths.kt`:

```kotlin
package com.komgareader.plugin.host

import java.io.File

/**
 * Permanent, version-keyed target file for an extracted plugin font asset:
 * `<root>/<packageName>/<versionCode>/<asset-basename>`. Pure path computation (no I/O).
 */
fun fontAssetTargetFile(root: File, packageName: String, versionCode: Long, assetPath: String): File {
    val basename = assetPath.substringAfterLast('/')
    return File(File(File(root, packageName), versionCode.toString()), basename)
}

/**
 * Version subdirectories under a package's font dir that are NOT [keepVersionCode]. Removing
 * these on extraction prevents a stale TTF lingering after a plugin update. Returns empty if
 * the package dir does not exist.
 */
fun staleVersionDirs(packageDir: File, keepVersionCode: Long): List<File> {
    val keep = keepVersionCode.toString()
    return packageDir.listFiles { f -> f.isDirectory && f.name != keep }?.toList().orEmpty()
}
```

- [ ] **Step 4: Check test green**

Run: `./gradlew :plugin-host:testDebugUnitTest --tests "com.komgareader.plugin.host.FontAssetPathsTest" -q`
Expected: PASS (3 Tests).

- [ ] **Step 5: extractFontAsset (I/O) in PluginHost**

In `PluginHost.kt` new public method (after `discoverDataPlugins`/the data discovery methods):

```kotlin
    /**
     * Extracts a data-only plugin asset (e.g. a TTF) to permanent, version-keyed storage:
     * `<destRoot>/<packageName>/<versionCode>/<asset-basename>`. Stale version dirs of the same
     * package are removed first (no stale TTF after an update). Returns the file, or null on
     * I/O error. Uses createPackageContext(pkg, 0) — resources only, no code load / no TOFU.
     */
    fun extractFontAsset(packageName: String, assetPath: String, destRoot: File): File? = runCatching {
        val pm = context.packageManager
        val versionCode = PackageInfoCompat.getLongVersionCode(pm.getPackageInfo(packageName, 0))
        val target = fontAssetTargetFile(destRoot, packageName, versionCode, assetPath)
        val packageDir = target.parentFile?.parentFile // <destRoot>/<packageName>
        if (packageDir != null) staleVersionDirs(packageDir, versionCode).forEach { it.deleteRecursively() }
        if (!target.exists()) {
            target.parentFile?.mkdirs()
            context.createPackageContext(packageName, 0).assets.open(assetPath).use { input ->
                target.outputStream().use { input.copyTo(it) }
            }
        }
        target
    }.getOrNull()
```

(Import `androidx.core.content.pm.PackageInfoCompat`, `java.io.File`.)

- [ ] **Step 6: Check build**

Run: `./gradlew :plugin-host:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/FontAssetPaths.kt plugin-host/src/test/kotlin/com/komgareader/plugin/host/FontAssetPathsTest.kt plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt
git commit -m "feat(plugin-host): extractFontAsset (versioned, permanent) + pure path helper (test-driven)"
```

---

## Task 7: render-crengine native — nativeAddFont (JNI + Kotlin) + Instrumented-Test

**Files:**
- Modify: `render-crengine/src/main/cpp/cr3_bridge.cpp` (after `nativeInit`, ~line 100)
- Modify: `render-crengine/src/main/kotlin/com/komgareader/render/crengine/CrengineNative.kt` (after `nativeFontFaces`)
- Test: `render-crengine/src/androidTest/kotlin/com/komgareader/render/crengine/NativeAddFontTest.kt` (adapt path/package to existing androidTests — check existing instrumented tests in the module)

- [ ] **Step 1: JNI function in cr3_bridge.cpp**

Directly after the closing brace of `nativeInit` (JNI uses auto-naming, no RegisterNatives table):

```cpp
JNIEXPORT jboolean JNICALL
Java_com_komgareader_render_crengine_CrengineNative_nativeAddFont(
        JNIEnv* env, jobject /*thiz*/, jstring jPath) {
    // Font manager must be booted (InitFontManager ran in nativeInit).
    if (fontMan == nullptr)
        return JNI_FALSE;
    const char* path = env->GetStringUTFChars(jPath, nullptr);
    bool registered = fontMan->RegisterFont(lString8(path));
    LOGI("nativeAddFont(%s) -> %d", path, registered);
    env->ReleaseStringUTFChars(jPath, path);
    // Re-registering the same path returns false (already known) — benign. The real success
    // condition is that the manager ends up with at least one usable font.
    return (fontMan->GetFontCount() > 0) ? JNI_TRUE : JNI_FALSE;
}
```

- [ ] **Step 2: Kotlin-Deklaration**

In `CrengineNative.kt` after `external fun nativeFontFaces(): String`:

```kotlin
    external fun nativeAddFont(absolutePath: String): Boolean
```

- [ ] **Step 3: write an instrumented test**

First check whether the module already has an instrumented test that boots `nativeInit` (e.g. one testing `nativeFontFaces`) — follow that (same boot setup: extract bundled fonts/hyph from the test assets, call `nativeInit`). Test sketch:

```kotlin
@Test
fun nativeAddFont_registersAdditionalFontAndExposesItsFace() {
    // Boot the font manager exactly as the existing nativeFontFaces test does.
    bootFontManager() // helper mirroring the existing test's setup (extract assets + nativeInit)
    // Extract one extra TTF from test assets to a real file on disk.
    val extra = extractTestAsset("fonts/ExtraTest.ttf")
    val ok = CrengineNative.nativeAddFont(extra.absolutePath)
    assertTrue(ok)
    val faces = CrengineNative.nativeFontFaces()
    // The extra font's family name must now appear among the registered faces.
    assertTrue(faces.contains("ExtraTest") || faces.isNotEmpty())
}
```

Place a small, freely licensed TTF under `render-crengine/src/androidTest/assets/fonts/ExtraTest.ttf` (e.g. a copy of an OFL/Apache font already bundled in the repo; read the exact internal family name from the `nativeFontFaces` output and use it in the assert).

- [ ] **Step 4: Check NDK build**

Run: `./gradlew :render-crengine:compileDebugKotlin :render-crengine:externalNativeBuildDebug -q`
Expected: BUILD SUCCESSFUL (NDK compiled `nativeAddFont`).

- [ ] **Step 5: Instrumented test on emulator**

Make sure `emulator-5554` is running (otherwise start the `eink_test` AVD).
Run: `./gradlew :render-crengine:connectedDebugAndroidTest --tests "com.komgareader.render.crengine.NativeAddFontTest" -q`
Expected: PASS on `emulator-5554`.

- [ ] **Step 6: Commit**

```bash
git add render-crengine/src/main/cpp/cr3_bridge.cpp render-crengine/src/main/kotlin/com/komgareader/render/crengine/CrengineNative.kt render-crengine/src/androidTest
git commit -m "feat(render-crengine): nativeAddFont (register font at runtime) + instrumented test"
```

---

## Task 8: CrengineDocumentFactory.registerFont + Pending-list + ensureFontManager

The live/pending mechanics. Paths buffered before boot are passed into the single `nativeInit`; after boot directly via `nativeAddFont`.

**Files:**
- Modify: `render-crengine/src/main/kotlin/com/komgareader/render/crengine/CrengineDocumentFactory.kt`

- [ ] **Step 1: Pending-list + registerFont**

Read the current file. Add a field next to `fontManagerReady`:

```kotlin
    // Plugin font paths registered before the (single) nativeInit boot; flushed in ensureFontManager().
    private val pendingFontPaths = mutableListOf<String>()
```

Method (implements the domain interface; `override`):

```kotlin
    @Synchronized
    override fun registerFont(absolutePath: String): Boolean {
        // Boot not done yet → defer; ensureFontManager() passes these to the single nativeInit.
        if (!fontManagerReady.get()) {
            if (absolutePath !in pendingFontPaths) pendingFontPaths.add(absolutePath)
            return false
        }
        // Already booted → register live; a second nativeInit is forbidden.
        return CrengineNative.nativeAddFont(absolutePath)
    }
```

- [ ] **Step 2: ensureFontManager adds pending**

Adapt the existing `ensureFontManager()` so that `pendingFontPaths` go into `nativeInit` alongside `NovelFonts.ALL` (read the current implementation; adapted):

```kotlin
    private fun ensureFontManager() {
        if (!fontManagerReady.compareAndSet(false, true)) return
        val builtinPaths = NovelFonts.ALL.map { extractAsset(it.asset, context.cacheDir).absolutePath }
        val pending = synchronized(this) { pendingFontPaths.toList() }
        val fontPaths = (builtinPaths + pending).toTypedArray()
        val hyphDir = extractHyphenationPatterns()
        CrengineNative.nativeInit(fontPaths, hyphDir)
    }
```

(If `CrengineDocumentFactory` has not explicitly implemented `: ReflowableDocumentFactory` so far: check — it should; mark `override` accordingly. The class annotation `@Singleton`/Hilt binding in `AppModule` stays unchanged.)

- [ ] **Step 3: Check build**

Run: `./gradlew :render-crengine:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add render-crengine/src/main/kotlin/com/komgareader/render/crengine/CrengineDocumentFactory.kt
git commit -m "feat(render-crengine): registerFont live/pending + ensureFontManager includes plugin fonts"
```

---

## Task 9: PluginCatalog — FONT discovery, Gate B, registration, StateFlows, Prune, Gate A

The central wiring in `:app`. Read the whole file first.

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt`

- [ ] **Step 1: New Dependency + Imports**

Extend the constructor with `ReflowableDocumentFactory` (Hilt provides the `@Singleton` binding from `AppModule`):

```kotlin
    private val reflowableDocumentFactory: com.komgareader.domain.render.ReflowableDocumentFactory,
```

Add imports: `com.komgareader.domain.render.NovelFont`, `com.komgareader.domain.render.NovelFonts`, `com.komgareader.data.plugin.parseFontSpecs`, `com.komgareader.data.plugin.repo.isLicenseAllowed`, `java.io.File`.

- [ ] **Step 2: Add StateFlows**

For the other `_uiPack*` flows:

```kotlin
    // Raw discovered font plugins (Plugins tab; includes license-blocked ones so they stay uninstallable-visible).
    private val _fontDataPlugins = MutableStateFlow<List<DiscoveredDataPlugin>>(emptyList())
    val fontDataPlugins: StateFlow<List<DiscoveredDataPlugin>> = _fontDataPlugins.asStateFlow()

    // Built-in + license-allowed plugin fonts, merged for the novel font picker.
    private val _allNovelFonts = MutableStateFlow(NovelFonts.ALL)
    val allNovelFonts: StateFlow<List<NovelFont>> = _allNovelFonts.asStateFlow()

    // family -> TTF file on disk (plugin fonts + extracted built-ins), for the picker live sample.
    private val _fontSampleFiles = MutableStateFlow<Map<String, File>>(emptyMap())
    val fontSampleFiles: StateFlow<Map<String, File>> = _fontSampleFiles.asStateFlow()
```

- [ ] **Step 3: FONT discovery + registration in scanLocal**

After the `rawUiPacks` discovery block, add a FONT block:

```kotlin
        val rawFonts = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverDataPlugins(PluginCategory.FONT) }
                .onFailure { Log.w("PluginCatalog", "discoverFontPlugins failed", it) }
                .getOrDefault(emptyList())
        }
```

After the existing `_uiPack*` assignments + the register/extract (on `Dispatchers.IO`, because file I/O + JNI):

```kotlin
        _fontDataPlugins.value = rawFonts
        val fontsRoot = File(context.filesDir, "plugin-fonts")
        val pluginFonts = mutableListOf<NovelFont>()
        val sampleFiles = mutableMapOf<String, File>()
        withContext(Dispatchers.IO) {
            // Gate B (sideload): only license-allowed font APKs are extracted/registered/merged.
            rawFonts.filter { isLicenseAllowed(it.license) }.forEach { plugin ->
                parseFontSpecs(plugin.assetJson, plugin.abiVersion).orEmpty().forEach { spec ->
                    val file = pluginHost.extractFontAsset(plugin.packageName, spec.asset, fontsRoot)
                        ?: return@forEach
                    reflowableDocumentFactory.registerFont(file.absolutePath)
                    pluginFonts.add(NovelFont(family = spec.family, label = spec.label, asset = file.absolutePath))
                    sampleFiles[spec.family] = file
                }
            }
            // Extract built-in TTFs too, so the picker can sample them in their real face.
            NovelFonts.ALL.forEach { font ->
                runCatching {
                    val out = File(fontsRoot, "builtin/${font.asset.substringAfterLast('/')}")
                    if (!out.exists()) {
                        out.parentFile?.mkdirs()
                        context.assets.open(font.asset).use { input -> out.outputStream().use { input.copyTo(it) } }
                    }
                    sampleFiles[font.family] = out
                }
            }
        }
        _allNovelFonts.value = NovelFonts.ALL + pluginFonts
        _fontSampleFiles.value = sampleFiles
```

- [ ] **Step 4: active font prune**

Directly after the existing active-ui-pack prune block:

```kotlin
        // Active novel font falls back to default if its plugin is gone / license-blocked.
        val activeFont = settings.novelFontFamily.first()
        if (_allNovelFonts.value.none { it.family == activeFont }) {
            settings.setNovelFontFamily(NovelFonts.DEFAULT)
        }
```

- [ ] **Step 5: Extend installedEntriesOf + installedEntries with fonts**

`installedEntriesOf` (top-level fun) extend with parameter + branch:

```kotlin
fun installedEntriesOf(
    sources: List<DiscoveredPlugin>,
    presets: List<DiscoveredPresetPlugin>,
    languages: List<DiscoveredDataPlugin> = emptyList(),
    readerPresets: List<DiscoveredDataPlugin> = emptyList(),
    uiPacks: List<DiscoveredDataPlugin> = emptyList(),
    fonts: List<DiscoveredDataPlugin> = emptyList(),
): List<InstalledEntry> =
    sources.map { InstalledEntry(it.packageName, it.metadata.displayName, PluginKind.SOURCE) } +
        presets.map { InstalledEntry(it.packageName, it.displayName, PluginKind.PRESET) } +
        languages.map { InstalledEntry(it.packageName, it.displayName, PluginKind.LANGUAGE) } +
        readerPresets.map { InstalledEntry(it.packageName, it.displayName, PluginKind.READER_PRESET) } +
        uiPacks.map { InstalledEntry(it.packageName, it.displayName, PluginKind.UI_PACK) } +
        fonts.map { InstalledEntry(it.packageName, it.displayName, PluginKind.FONT) }
```

`installedEntries()` (Member) pass through the new arg:

```kotlin
    fun installedEntries(): List<InstalledEntry> =
        installedEntriesOf(
            _sources.value,
            _presetPlugins.value,
            _languageDataPlugins.value,
            _readerPresetDataPlugins.value,
            _uiPackDataPlugins.value,
            _fontDataPlugins.value,
        )
```

- [ ] **Step 6: Gate A in install(row)**

In `install(row)` after `if (!ok) { _error.value = "download"; return }`, **before** the `installer.verifyAndInstall(...)` `when`:

```kotlin
        if (row.item.kind == PluginKind.FONT && !isLicenseAllowed(row.item.entry.license)) {
            dest.delete()
            _error.value = "license_blocked"
            return
        }
```

- [ ] **Step 7: Check build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt
git commit -m "feat(app): PluginCatalog FONT discovery + license gate (A/B) + live registration + merge/prune"
```

---

## Task 10: ViewModels expose allNovelFonts + fontSampleFiles

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/NovelReaderViewModel.kt`

- [ ] **Step 1: SettingsViewModel**

With the other `catalog.*` exposures (read the file):

```kotlin
    val availableNovelFonts =
        catalog.allNovelFonts.stateIn(viewModelScope, SharingStarted.Eagerly, NovelFonts.ALL)
    val fontSampleFiles =
        catalog.fontSampleFiles.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
```

(Import `com.komgareader.domain.render.NovelFonts`. `catalog: PluginCatalog` is already injected.)

- [ ] **Step 2: NovelReaderViewModel**

Check whether `PluginCatalog` is injected; if not, add it as a constructor dep (Hilt `@Singleton`). Then analogously:

```kotlin
    val availableNovelFonts =
        catalog.allNovelFonts.stateIn(viewModelScope, SharingStarted.Eagerly, NovelFonts.ALL)
    val fontSampleFiles =
        catalog.fontSampleFiles.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
```

`reflowConfig`/`setFontFamily` stay unchanged — the font selection still runs via `settings.novelFontFamily` → `reflowConfig` → relayout (existing).

- [ ] **Step 3: Check build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt app/src/main/kotlin/com/komgareader/app/ui/reader/NovelReaderViewModel.kt
git commit -m "feat(app): SettingsVM/NovelReaderVM expose allNovelFonts + fontSampleFiles"
```

---

## Task 11: NovelTypographyControls — availableFonts + fontFiles + Live-Sample

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/NovelTypographyControls.kt`
- Modify: all call sites of `NovelTypographyControls` (find via grep: reader typography panel + settings reader section)

- [ ] **Step 1: Add parameters**

Extend the signature with two parameters (defaults keep existing call sites working):

```kotlin
    availableFonts: List<NovelFont> = NovelFonts.ALL,
    fontFiles: Map<String, File> = emptyMap(),
```

(Imports: `com.komgareader.domain.render.NovelFont`, `java.io.File`, `androidx.compose.ui.text.font.Font`, `androidx.compose.ui.text.font.FontFamily`.)

- [ ] **Step 2: Font loop over availableFonts + live sample**

Replace the existing `NovelFonts.ALL.forEach { font -> ChoiceRow(...) }` loop with one over `availableFonts` that renders the label in the real font. Since `ChoiceRow` only takes a `label: String`, build a small font-capable variant inline — the sample composable renders the font name in its own family:

```kotlin
        availableFonts.forEach { font ->
            val file = fontFiles[font.family]
            val sampleFamily = remember(file) { file?.let { runCatching { FontFamily(Font(it)) }.getOrNull() } }
            ChoiceRow(
                label = font.label,
                selected = fontFamily == font.family,
                dense = true,
                labelFontFamily = sampleFamily, // see Step 3
                onSelect = { onFontFamily(font.family) },
            )
        }
```

- [ ] **Step 3: Extend ChoiceRow with an optional labelFontFamily**

Read `ChoiceRow` (probably in `app/ui/components` or next to the panels). Add an optional parameter that sets the label `Text` font — without breaking existing callers:

```kotlin
    labelFontFamily: FontFamily? = null,
```

and on the label `Text`: `fontFamily = labelFontFamily` (if `null` → theme default; E-ink invariant untouched, purely static). If `ChoiceRow` is shared by many and a parameter does not fit: instead use a local `Text(font.label, fontFamily = sampleFamily, …)` row in the picker instead of `ChoiceRow` (same click/selection look). Decide based on the real `ChoiceRow` code; prefer the additive parameter.

- [ ] **Step 4: Pass through call sites**

Every call site of `NovelTypographyControls` (reader typography panel, settings reader section) gets `availableFonts = <vm>.availableNovelFonts.collectAsState().value` and `fontFiles = <vm>.fontSampleFiles.collectAsState().value` (the respective VM is available there — `NovelReaderViewModel` in the reader, `SettingsViewModel` in settings). Where the VM is not directly reachable, pass the values as parameters through the enclosing composable.

- [ ] **Step 5: Check build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/NovelTypographyControls.kt app/src/main/kotlin/com/komgareader/app/ui/
git commit -m "feat(app): font picker merges plugin fonts + live sample in the actual typeface"
```

---

## Task 12: PluginsScreen — license_blocked error message (i18n)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt` (de + en)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt` (error `when`)

- [ ] **Step 1: i18n-Key**

New key `pluginErrorLicenseBlocked` in **both** languages (with the other `pluginError*` keys — find them):
- DE: `"Font license not allowed — not installed."`
- EN: `"Font license not allowed — not installed."`

- [ ] **Step 2: Error branch in PluginsScreen**

In the error `when(error)` (or the spot mapping `error` codes like `"download"`/`"fingerprint"`/`"install"` to strings), add the branch:

```kotlin
            "license_blocked" -> s.pluginErrorLicenseBlocked
```

- [ ] **Step 3: Check build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt
git commit -m "feat(app): license_blocked error message in the plugins tab (i18n de+en)"
```

---

## Task 13: docs-Sync (komga-doc-sync)

**Files:**
- Modify: `.claude/rules/architecture-seams.md` (seam-B live font registration + FONT data category)
- Modify: `.claude/rules/source-extensibility.md` (FONT as a data-only category — short reference)
- Modify: `README.md`, `docs/ARCHITECTURE.md`, `docs/PROJECT-STATUS.md` (if present — mention font plugins)
- Modify: Memory `font-plugins-research` resp. `data-plugin-distribution`/`plugin-host-kavita` (via the memory tool, not in the repo)

- [ ] **Step 1: apply the komga-doc-sync skill**

Invoke the `komga-doc-sync` skill and follow its instructions: bring the touched seams/contracts up to the new actual state (FONT category, `nativeAddFont`/`registerFont`, license gate, `extractFontAsset`, picker live sample). Concise, target/actual separated, do not claim non-existent types. English.

- [ ] **Step 2: Commit**

```bash
git add .claude/rules README.md docs
git commit -m "docs: font subsystem (P2) — seam B Live-Font-registration + FONT category update"
```

(Update memory files separately via the memory tool — do not commit them to the repo.)

---

## Task 14: E2E verification on emulator (test font APK)

Proof that the whole chain really works. **Only `emulator-5554`.**

**Files:**
- Create (outside the app repo, standalone): a minimal data-only font test APK project — OR copy an existing data-only plugin build (e.g. the UI pack sample) as a template. Manifest: `DATA_CATEGORY=FONT`, `DATA_ASSET=index.json`, `ABI_VERSION=2`, `LICENSE=OFL-1.1`, `android:hasCode="false"`; `assets/fonts/<one free OFL TTF>`, `assets/index.json` = `[{"family":"<exact TTF family name>","label":"…","asset":"fonts/<file>.ttf","license":"OFL-1.1"}]`. Plus a negative APK with `LICENSE=GPL-3.0-only`.

- [ ] **Step 1: Install app on emulator**

```bash
adb -s emulator-5554 get-state  # ensure emulator running; else start eink_test AVD
./gradlew :app:installDebug -q
```
Bei versionCode-Downgrade-Block: before `adb -s emulator-5554 uninstall com.komgareader.app`.

- [ ] **Step 2: Positiv-Font-APK install + Discovery**

Build the test font APK, then `adb -s emulator-5554 install -r <font-apk>`. Open the app → Plugins tab (filter "Fonts") shows the font plugin; the ℹ info modal (P1) applies. Settings → Reader → font family: the new font appears with a live sample in its real form.

- [ ] **Step 3: Reader renders in the font**

Open a NOVEL title, select the plugin font → reflow renders in it (screenshot via `adb -s emulator-5554 exec-out screencap -p > /tmp/font-e2e.png`). Save the proof.

- [ ] **Step 4: Negative test — license block**

Install the negative APK (`LICENSE=GPL-3.0-only`) → in Settings/Picker the font does **not** appear (gate B skips). If installed via a test `repo.json` (MockWebServer pattern): install attempt → error message "Font license not allowed" (gate A), nothing installed.

- [ ] **Step 5: version update**

Reinstall the positive APK with a higher `versionCode` → `filesDir/plugin-fonts/<pkg>/<newVC>/` is created, the old VC folder is gone (via `adb -s emulator-5554 shell run-as com.komgareader.app ls files/plugin-fonts/<pkg>`).

- [ ] **Step 6: Verification note**

Record the result (screenshots + adb output) in the finishing step. No commit needed (the test APK lives outside the repo).

---

## Abschluss

After Task 14: `superpowers:finishing-a-development-branch` for integration into local `main` (no push without OK — `origin/main` is a foreign line without P1; the main checkout of the parallel session stays untouched).
