# Data-Plugin Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Generalize the color-preset-specific data-only plugin mechanism into a categorized, generic mechanism (`PluginCategory` enum, ABI 1→2 additive, `DATA_CATEGORY`/`DATA_ASSET` manifest keys, generic `discoverDataPlugins(category)`), without a color-preset regression.

**Architecture:** `plugin-api` (pure JVM) gets the `PluginCategory` enum + ABI bump. `plugin-host` (Android lib) gets a pure manifest resolver function (legacy-alias capable), the generic `DiscoveredDataPlugin` type and `discoverDataPlugins(category)`; `discoverColorPresetPlugins()` becomes a thin wrapper over it, so all color-preset call sites (PluginCatalog, PluginsScreen, E2E) and the `DiscoveredPresetPlugin` type stay unchanged. Pure logic unit-tested, discovery secured by the existing color-preset E2E.

**Tech Stack:** Kotlin, Gradle (Android + pure JVM modules), JUnit/kotlin.test (unit), AndroidJUnit4 (E2E), org.json.

**Worktree:** `/home/gabriel/Documents/Projekte/komga-reader-json-plugins` (branch `feat/json-data-plugins`). All paths relative to it. Run all `git`/`gradle` commands from this directory.

---

## File Structure

**New:**
- `plugin-api/src/main/kotlin/com/komgareader/plugin/PluginCategory.kt` — data-only category enum
- `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DataPluginManifest.kt` — pure manifest resolver (category + asset, legacy alias)
- `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredDataPlugin.kt` — generic discovery type
- `plugin-host/src/test/kotlin/com/komgareader/plugin/host/DataPluginManifestTest.kt` — resolver unit tests
- `plugin-host/src/test/kotlin/com/komgareader/plugin/host/AbiGateTest.kt` — ABI boundary tests (bump proof)
- `plugins/README.md` — `/plugins/` convention
- `plugins/_template-data/` — data-only plugin template (manifest snippet, build.gradle.kts, asset, README)

**Changed:**
- `plugin-api/src/main/kotlin/com/komgareader/plugin/ColorPresetSpec.kt` — `PluginAbi.VERSION = 2`
- `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt` — add `DATA_CATEGORY`/`DATA_ASSET`
- `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt` — `discoverDataPlugins`, `discoverColorPresetPlugins` as wrapper
- `.claude/rules/architecture-seams.md` — update loader current state (docs-match-code)

**Untouched (proof of losslessness):** `DiscoveredPresetPlugin.kt`, `PresetSpecParser.kt`, `PluginCatalog.kt`, `PluginsScreen.kt`, `PluginColorPresetTest.kt`.

---

### Task 1: `PluginCategory` enum + ABI bump

**Files:**
- Create: `plugin-api/src/main/kotlin/com/komgareader/plugin/PluginCategory.kt`
- Modify: `plugin-api/src/main/kotlin/com/komgareader/plugin/ColorPresetSpec.kt:4-7`
- Test: `plugin-host/src/test/kotlin/com/komgareader/plugin/host/AbiGateTest.kt`

- [ ] **Step 1: Write the failing test** (`AbiGateTest.kt`)

```kotlin
package com.komgareader.plugin.host

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AbiGateTest {
    @Test fun acceptsV1AndV2() {
        assertTrue(AbiGate.isCompatible(1))
        assertTrue(AbiGate.isCompatible(2))
    }

    @Test fun rejectsBelowMinAndAboveVersion() {
        assertFalse(AbiGate.isCompatible(0))
        assertFalse(AbiGate.isCompatible(3))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :plugin-host:test --tests "com.komgareader.plugin.host.AbiGateTest"`
Expected: FAIL — `acceptsV1AndV2` fails because `AbiGate.isCompatible(2)` is still `false` (VERSION=1).

- [ ] **Step 3: Bump ABI VERSION** (`ColorPresetSpec.kt`, lines 4-7)

```kotlin
/** ABI gate as two integers (no semver string) — plugin plan decision 2.
 *  VERSION 2 = additive extension (data-only plugin categories, [PluginCategory]).
 *  MIN_SUPPORTED stays 1: color-preset v1 APKs keep loading unchanged. */
object PluginAbi {
    const val VERSION = 2
    const val MIN_SUPPORTED = 1
}
```

- [ ] **Step 4: Create `PluginCategory.kt`**

```kotlin
package com.komgareader.plugin

/**
 * Categories for **data-only** plugins (no code, only a JSON asset). Code source plugins
 * run via [com.komgareader.plugin.host.PluginManifestKeys.ENTRY_CLASS] and have
 * NO entry here. Adding a new category = additive, no ABI break.
 */
enum class PluginCategory { COLOR_PRESET, READER_PRESET, LANGUAGE }
```

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew :plugin-host:test --tests "com.komgareader.plugin.host.AbiGateTest"`
Expected: PASS (both tests green).

- [ ] **Step 6: Commit**

```bash
git add plugin-api/src/main/kotlin/com/komgareader/plugin/PluginCategory.kt \
        plugin-api/src/main/kotlin/com/komgareader/plugin/ColorPresetSpec.kt \
        plugin-host/src/test/kotlin/com/komgareader/plugin/host/AbiGateTest.kt
git commit -m "feat(plugin-api): PluginCategory enum + ABI VERSION 1->2 (additive)"
```

---

### Task 2: Manifest keys + pure manifest resolver

Pure function that derives category + asset name from the three manifest values (`DATA_CATEGORY`, `DATA_ASSET`, legacy `COLOR_PRESETS`). Legacy alias: `COLOR_PRESETS` present → `COLOR_PRESET` + its value as asset. No Android, fully unit-testable.

**Files:**
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt`
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DataPluginManifest.kt`
- Test: `plugin-host/src/test/kotlin/com/komgareader/plugin/host/DataPluginManifestTest.kt`

- [ ] **Step 1: Write the failing test** (`DataPluginManifestTest.kt`)

```kotlin
package com.komgareader.plugin.host

import com.komgareader.plugin.PluginCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DataPluginManifestTest {

    @Test fun resolvesExplicitCategoryAndAsset() {
        val r = resolveDataPluginManifest(
            dataCategory = "LANGUAGE", dataAsset = "lang_es.json", legacyColorPresets = null,
        )
        assertEquals(PluginCategory.LANGUAGE to "lang_es.json", r)
    }

    @Test fun legacyColorPresetsKeyMapsToColorPresetCategory() {
        val r = resolveDataPluginManifest(
            dataCategory = null, dataAsset = null, legacyColorPresets = "presets.json",
        )
        assertEquals(PluginCategory.COLOR_PRESET to "presets.json", r)
    }

    @Test fun explicitCategoryWinsOverLegacy() {
        val r = resolveDataPluginManifest(
            dataCategory = "READER_PRESET", dataAsset = "rp.json", legacyColorPresets = "old.json",
        )
        assertEquals(PluginCategory.READER_PRESET to "rp.json", r)
    }

    @Test fun nullWhenNoKeysPresent() {
        assertNull(resolveDataPluginManifest(null, null, null))
    }

    @Test fun nullWhenCategoryWithoutAsset() {
        assertNull(resolveDataPluginManifest("LANGUAGE", null, null))
    }

    @Test fun nullWhenUnknownCategory() {
        assertNull(resolveDataPluginManifest("BOGUS", "x.json", null))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :plugin-host:test --tests "com.komgareader.plugin.host.DataPluginManifestTest"`
Expected: FAIL — `resolveDataPluginManifest` is not defined (compile error).

- [ ] **Step 3: Add manifest keys** (`PluginManifestKeys.kt`, insert after the `COLOR_PRESETS` block)

```kotlin
    /**
     * Generic data-only plugin category key. Value = one of
     * [com.komgareader.plugin.PluginCategory] (`COLOR_PRESET`|`READER_PRESET`|`LANGUAGE`).
     * Together with [DATA_ASSET], the successor of the category-specific [COLOR_PRESETS].
     */
    const val DATA_CATEGORY = "com.komgareader.plugin.DATA_CATEGORY"

    /** Asset file name (relative to `assets/`) of the data-only JSON payload. */
    const val DATA_ASSET = "com.komgareader.plugin.DATA_ASSET"
```

- [ ] **Step 4: Create `DataPluginManifest.kt`**

```kotlin
package com.komgareader.plugin.host

import com.komgareader.plugin.PluginCategory

/**
 * Pure derivation of the data-only plugin identity from the manifest metadata. No Android,
 * no I/O — the host passes the three raw values in.
 *
 * - Explicit [PluginManifestKeys.DATA_CATEGORY] + [PluginManifestKeys.DATA_ASSET] take precedence.
 * - Legacy: only [PluginManifestKeys.COLOR_PRESETS] present → ([PluginCategory.COLOR_PRESET], its value).
 *   So old color-preset APKs stay loadable without a rebuild.
 *
 * Returns `null` when no data-only declaration is present, the asset is missing, or the category
 * is unknown.
 */
fun resolveDataPluginManifest(
    dataCategory: String?,
    dataAsset: String?,
    legacyColorPresets: String?,
): Pair<PluginCategory, String>? {
    if (dataCategory != null) {
        val asset = dataAsset?.takeIf { it.isNotBlank() } ?: return null
        val category = runCatching { PluginCategory.valueOf(dataCategory.trim()) }.getOrNull() ?: return null
        return category to asset
    }
    val legacy = legacyColorPresets?.takeIf { it.isNotBlank() } ?: return null
    return PluginCategory.COLOR_PRESET to legacy
}
```

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew :plugin-host:test --tests "com.komgareader.plugin.host.DataPluginManifestTest"`
Expected: PASS (all 6 tests green).

- [ ] **Step 6: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt \
        plugin-host/src/main/kotlin/com/komgareader/plugin/host/DataPluginManifest.kt \
        plugin-host/src/test/kotlin/com/komgareader/plugin/host/DataPluginManifestTest.kt
git commit -m "feat(plugin-host): DATA_CATEGORY/DATA_ASSET keys + pure resolver (legacy alias)"
```

---

### Task 3: `DiscoveredDataPlugin` type

**Files:**
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredDataPlugin.kt`

- [ ] **Step 1: Create `DiscoveredDataPlugin.kt`**

```kotlin
package com.komgareader.plugin.host

import com.komgareader.plugin.PluginCategory

/**
 * An installed, ABI-compatible **data-only** plugin of any category. Carries the already-read
 * asset JSON string — NO plugin code is loaded (asset via `createPackageContext(pkg, 0)`,
 * flags 0 = resources only). The category-specific interpretation (parsing/clamping) happens
 * on top of this (e.g. [parsePresetSpecs] for [PluginCategory.COLOR_PRESET]).
 *
 * No `signatureSha256`: data-only plugins never execute code → no TOFU/signature pinning needed.
 */
data class DiscoveredDataPlugin(
    val packageName: String,
    val category: PluginCategory,
    val abiVersion: Int,
    val assetName: String,
    val displayName: String,
    val assetJson: String,
)
```

- [ ] **Step 2: Verify it compiles**

Run: `./gradlew :plugin-host:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredDataPlugin.kt
git commit -m "feat(plugin-host): generic DiscoveredDataPlugin type"
```

---

### Task 4: `discoverDataPlugins` + color preset as wrapper

`discoverDataPlugins(category)` replaces the fixed color-preset scan loop. `discoverColorPresetPlugins()` keeps its signature **and** return type (`List<DiscoveredPresetPlugin>`), but delegates to the generic discovery + `parsePresetSpecs`. All color-preset call sites stay untouched.

**Files:**
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt` (method `discoverColorPresetPlugins`, import section)

- [ ] **Step 1: Replace `discoverColorPresetPlugins` with generic discovery + wrapper**

Replace the complete `discoverColorPresetPlugins()` method (incl. its KDoc) with:

```kotlin
    /**
     * Generic discovery of all installed, ABI-compatible **data-only** plugins of a
     * [category]. Per package, reads category+asset from the manifest metadata (via the pure
     * [resolveDataPluginManifest], legacy-`COLOR_PRESETS`-capable) and the asset via
     * `createPackageContext(pkg, 0)` — **flags 0 = resources only, NO code**: no PathClassLoader,
     * no signature check, no multidex. Only a file is read, plugin code is never
     * executed. Package visibility via the app manifest's `QUERY_ALL_PACKAGES`. The JSON
     * interpretation is done by the caller (e.g. [discoverColorPresetPlugins] → [parsePresetSpecs]).
     */
    fun discoverDataPlugins(category: com.komgareader.plugin.PluginCategory): List<DiscoveredDataPlugin> {
        val pm = context.packageManager
        val packages = pm.getInstalledPackages(PackageManager.GET_META_DATA)
        return packages.mapNotNull { pkg ->
            val meta = pkg.applicationInfo?.metaData ?: return@mapNotNull null
            val resolved = resolveDataPluginManifest(
                dataCategory = meta.getString(PluginManifestKeys.DATA_CATEGORY),
                dataAsset = meta.getString(PluginManifestKeys.DATA_ASSET),
                legacyColorPresets = meta.getString(PluginManifestKeys.COLOR_PRESETS),
            ) ?: return@mapNotNull null
            val (resolvedCategory, assetName) = resolved
            if (resolvedCategory != category) return@mapNotNull null
            val abi = readAbiVersion(meta) ?: return@mapNotNull null
            if (!AbiGate.isCompatible(abi)) return@mapNotNull null
            val json = runCatching {
                context.createPackageContext(pkg.packageName, 0)
                    .assets.open(assetName).bufferedReader().use { it.readText() }
            }.getOrNull() ?: return@mapNotNull null
            val label = pkg.applicationInfo?.let { appInfo ->
                runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrNull()?.ifBlank { null }
            } ?: pkg.packageName
            DiscoveredDataPlugin(pkg.packageName, resolvedCategory, abi, assetName, label, json)
        }
    }

    /**
     * All installed, ABI-compatible **data-only** color-preset plugins (type c) — thin wrapper
     * over [discoverDataPlugins] for [com.komgareader.plugin.PluginCategory.COLOR_PRESET]. Parses the
     * asset JSON via [parsePresetSpecs]; empty/broken assets are discarded.
     */
    fun discoverColorPresetPlugins(): List<DiscoveredPresetPlugin> =
        discoverDataPlugins(com.komgareader.plugin.PluginCategory.COLOR_PRESET).mapNotNull { d ->
            val specs = parsePresetSpecs(d.assetJson, d.abiVersion)?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            DiscoveredPresetPlugin(d.packageName, d.displayName, d.abiVersion, specs)
        }
```

- [ ] **Step 2: Verify `plugin-host` compiles and unit tests stay green**

Run: `./gradlew :plugin-host:test`
Expected: BUILD SUCCESSFUL — `PresetSpecParserTest`, `DataPluginManifestTest`, `AbiGateTest` all green. (No new unit tests here: the Android discovery is secured by the E2E in Task 5, the pure logic by Task 2.)

- [ ] **Step 3: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt
git commit -m "refactor(plugin-host): discoverColorPresetPlugins via generic discoverDataPlugins"
```

---

### Task 5: Regression proof — color-preset E2E green

No code change. Proves that the generalization does not break the existing color-preset path. The E2E (`PluginColorPresetTest`) skips itself when the Kindle preset APK is not installed (`assumeTrue`).

**Files:** none (verification).

- [ ] **Step 1: Build the app + androidTest assemble**

Run: `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`
Expected: BUILD SUCCESSFUL (compiles against the changed `discoverColorPresetPlugins` signature — proves call-site compatibility in `PluginCatalog`/`PluginsScreen`).

- [ ] **Step 2: Run the color-preset E2E (emulator `eink_test` running, Kindle preset APK installed)**

If the Kindle preset APK is available, install it (`adb install -r <kindle-preset.apk>`), then:
Run: `./gradlew :app:connectedDebugAndroidTest --tests "com.komgareader.app.ci.PluginColorPresetTest"`
Expected: PASS — `preset_plugin_discovered_and_specs_parsed` green (plugin discovered via the generic discovery, specs parsed).
If the APK cannot be provisioned: the test is **skipped** (assumeTrue) — not an error, but note in the commit that the E2E was skipped for lack of the APK.

- [ ] **Step 3: Commit (only if verification notes/no file — otherwise skip)**

No file change → no commit needed. Record the result in the task review.

---

### Task 6: `/plugins/` convention + data-only template

Documents the `/plugins/<name>/` convention (own git repo per plugin, gitignored in the main repo) and delivers a data-only template that Spec-2 plugins (es/fr/it, reader presets) only need to fill in.

**Files:**
- Create: `plugins/README.md`
- Create: `plugins/_template-data/README.md`
- Create: `plugins/_template-data/src/main/AndroidManifest.xml`
- Create: `plugins/_template-data/src/main/assets/data.json`
- Modify: `.gitignore` (convention: ignore `/plugins/*/` except `_template-data` + README)

- [ ] **Step 1: Check current .gitignore for the plugin convention**

Run: `grep -n "plugin" .gitignore`
Expected: shows the existing Kavita ignore line (e.g. `plugin/komga-kavita-source/`). Use it as orientation.

- [ ] **Step 2: Create `plugins/README.md`**

```markdown
# `/plugins/` — external plugin repos

Each plugin is its **own git repo** under `plugins/<name>/`, **gitignored** in the main repo
(like the Kavita source plugin). Only this `README.md` and the `_template-data/` template stay checked in.

## Plugin types

| Type | Manifest declaration | Code? | Reference |
|---|---|---|---|
| Source (a) | `com.komgareader.plugin.SOURCE` (entry class) + `ABI_VERSION` | yes | Kavita plugin |
| Color preset (c) | `DATA_CATEGORY=COLOR_PRESET` + `DATA_ASSET` + `ABI_VERSION` | no | `_template-data/` |
| Reader preset (c) | `DATA_CATEGORY=READER_PRESET` + `DATA_ASSET` + `ABI_VERSION` | no | `_template-data/` |
| Language (c) | `DATA_CATEGORY=LANGUAGE` + `DATA_ASSET` + `ABI_VERSION` | no | `_template-data/` |

Data-only plugins (c) carry **no code** — only a JSON asset + manifest metadata. The host
reads the asset via `createPackageContext(pkg, 0)` (resources only, no classloader/TOFU).

## Building a data-only plugin

1. Copy `_template-data/` into a new repo `plugins/<name>/`.
2. In `AndroidManifest.xml` set the `DATA_CATEGORY`, adjust `applicationId`/label.
3. Fill `assets/data.json` with the category's payload (schema see Spec 2).
4. Build the APK, install on the device (`adb install -r …`).
5. In the app: Plugins tab → the plugin is discovered automatically (category-specific home UI).

ABI: currently `2` (`PluginAbi.VERSION`). The plugin must declare `ABI_VERSION` in `[1, 2]`.
```

- [ ] **Step 3: Create `plugins/_template-data/src/main/AndroidManifest.xml`**

```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- Data-only plugin template. NO code — only metadata + assets/data.json.
     Set DATA_CATEGORY to COLOR_PRESET | READER_PRESET | LANGUAGE. -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="Komga Data Plugin">
        <meta-data
            android:name="com.komgareader.plugin.DATA_CATEGORY"
            android:value="LANGUAGE" />
        <meta-data
            android:name="com.komgareader.plugin.DATA_ASSET"
            android:value="data.json" />
        <meta-data
            android:name="com.komgareader.plugin.ABI_VERSION"
            android:value="2" />
    </application>
</manifest>
```

- [ ] **Step 4: Create `plugins/_template-data/src/main/assets/data.json`**

```json
[]
```

- [ ] **Step 5: Create `plugins/_template-data/README.md`**

```markdown
# Data-only plugin template

Copy template for color-preset, reader-preset and language plugins (data-only, no code).

- `src/main/AndroidManifest.xml` — `DATA_CATEGORY` (COLOR_PRESET|READER_PRESET|LANGUAGE),
  `DATA_ASSET` (asset name), `ABI_VERSION` (in `[1,2]`).
- `src/main/assets/data.json` — the payload. Shape per category (schema in Spec 2 /
  `2026-06-12-data-plugin-foundation-design.md`). Currently empty (`[]`).

Build: minimal Android library/app APK setup analogous to the Kindle color-preset plugin.
The asset is only **read** by the host, never executed.
```

- [ ] **Step 6: Add `/plugins/` ignore rule** (`.gitignore`, append at the end)

```gitignore
# External plugin repos: each plugin its own git repo, not in the main repo (see plugins/README.md).
/plugins/*/
!/plugins/_template-data/
```

- [ ] **Step 7: Verify the template + README are tracked, foreign repos ignored**

Run: `git add plugins .gitignore && git status --short plugins`
Expected: only `plugins/README.md`, `plugins/_template-data/**` and `.gitignore` staged; no foreign plugin repos.

- [ ] **Step 8: Commit**

```bash
git commit -m "docs(plugins): /plugins convention + data-only plugin template"
```

---

### Task 7: docs-match-code — update `architecture-seams.md`

**Files:**
- Modify: `.claude/rules/architecture-seams.md` (plugin loader current-state section)

- [ ] **Step 1: Locate the data-only/color-preset current-state passage**

Run: `grep -n "discoverColorPresetPlugins\|COLOR_PRESETS\|data-only\|createPackageContext(pkg, 0)" .claude/rules/architecture-seams.md`
Expected: finds the spot(s) describing the color-preset loader as the current state.

- [ ] **Step 2: Add a concise current-state update sentence** at the right place in the plugin loader section (insert verbatim):

```markdown
- **Data-only discovery generalized (current state, 2026-06-12):** The data-only mechanism is now
  **categorized**: `PluginCategory{COLOR_PRESET,READER_PRESET,LANGUAGE}` (plugin-api, ABI
  `VERSION=2`/`MIN_SUPPORTED=1`, additive). Manifest keys `DATA_CATEGORY`+`DATA_ASSET` (with
  legacy alias `COLOR_PRESETS`). `PluginHost.discoverDataPlugins(category)` is the generic
  discovery (pure `resolveDataPluginManifest` helper); `discoverColorPresetPlugins()` is only
  a thin wrapper over it (+ `parsePresetSpecs`). Reader-preset/language plugins (Spec 2)
  attach as new categories without a discovery rework. Template/convention: `/plugins/`.
```

- [ ] **Step 3: Commit**

```bash
git add .claude/rules/architecture-seams.md
git commit -m "docs(rules): architecture-seams — generalized data-only plugin discovery (current state)"
```

---

## Self-Review result

- **Spec coverage:** A (Task 1) · B manifest keys+legacy (Task 2) · C `DiscoveredDataPlugin`+`discoverDataPlugins`+wrapper (Task 3,4) · D color-preset rewiring+proof (Task 4,5) · E `/plugins`+template (Task 6) · F tests (Task 1,2,4,5) · docs-match-code (Task 7). All covered.
- **Placeholder scan:** no TBD/"appropriate error handling"; code complete in every code step.
- **Type consistency:** `resolveDataPluginManifest(dataCategory, dataAsset, legacyColorPresets): Pair<PluginCategory,String>?` identical in Task 2 test, Task 2 impl, Task 4 call. `DiscoveredDataPlugin(packageName, category, abiVersion, assetName, displayName, assetJson)` identical Task 3 def ↔ Task 4 construction. `discoverColorPresetPlugins(): List<DiscoveredPresetPlugin>` unchanged (call sites green).
```
