# Panel-Confidence Config + Misdetection Capture Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An adjustable minimum confidence for YOLO panel detection (gear on the data-only plugin), a debug overlay with panel number + score, and a 1-tap capture of misdetected pages into a SAF folder for PC labeling.

**Architecture:** Score is passed through in the ComicCutter lib via `PanelRect`/`NormRect` (release 0.4.0). The host gets a generic config mechanism for data-only plugins (schema via `config.json` asset + manifest key `DATA_CONFIG`, values as Room KV `plugincfg:<pkg>:<key>`, gear on `DataPluginRow`, slider in the reused `PluginConfigForm`). `PanelSourceProvider` reads the confidence instead of the hardcoded 0.25. Capture uses SAF tree URI + `DocumentFile`.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Room, ComicCutter (JitPack KMP lib), onnxruntime-android, JUnit 5 + kotlin.test + MockK.

## Global Constraints

- ComicCutter changes are **additive** (`score: Float = 1.0f` default) — existing callers must not break.
- ComicCutter release **0.4.0**; komga-reader bumps both artifacts (`comic-cutter-jvm`, `comic-cutter-onnx-jvm`) to `0.4.0`.
- Confidence slider: **range 0.1–1.0, default 0.25, step 0.05**. NMS/IoU stay hardcoded (`0.7f, 0.0f, null`).
- Persistence: Room KV via existing `SettingsDao`, key schema `plugincfg:<packageName>:<fieldKey>`. **No new table.**
- SAF: **tree** URI via `ActivityResultContracts.OpenDocumentTree()` + `takePersistableUriPermission(uri, READ|WRITE)`. **No** raw file path. Writing via `DocumentFile`/`ContentResolver`.
- Sidecar JSON = mllabeltool prediction format, **pixel-space**: `{ \"items\": [ { \"box\": [x,y,w,h], \"label\": \"panel\", \"score\": <float> } ] }`.
- ABI: raise `PluginAbi.VERSION` additively from 3 → **4**; `MIN_SUPPORTED` stays 1.
- Pure units in `src/test/kotlin` (JUnit 5 + `kotlin.test`), style like `ColorPresetImporterTest`. Functional Core / Imperative Shell: parser + JSON building pure + tested, SAF I/O in a thin app shell.
- Reader package `com.komgareader.model.panel.yolo` is the PANEL_MODEL plugin package name (constant in `PanelSourceProvider`).
- Commits per repo (ComicCutter / komga-reader / KomgaReaderPlugins have separate git roots). Commit footer: `Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>`.

---

## Phase 1 — ComicCutter (repo: `~/Documents/Projekte/ComicCutter`, release 0.4.0)

### Task 1: Score on `PanelRect` + `MlFilter` passes it through

**Files:**
- Modify: `src/commonMain/kotlin/com/panela/comiccutter/Panel.kt`
- Modify: `src/commonMain/kotlin/com/panela/comiccutter/MlFilter.kt` (method `apply`, last `.map` line)
- Test: `src/commonTest/kotlin/com/panela/comiccutter/MlFilterTest.kt`

**Interfaces:**
- Produces: `PanelRect(x, y, width, height, score: Float = 1.0f)`; `MlFilter.apply(...)` returns `PanelRect`s with the score of the surviving `RawDetection`.

- [ ] **Step 1: Failing test** — add in `MlFilterTest.kt`:

```kotlin
@Test
fun apply_carries_detection_score_into_panel() {
    val filter = MlFilter(minScore = 0.1f, nmsIoU = 0.5f, minAreaFraction = 0.0f, keepClass = null)
    val dets = listOf(RawDetection(x = 0, y = 0, width = 50, height = 50, score = 0.83f, cls = 0))
    val panels = filter.apply(dets, pageW = 100, pageH = 100)
    assertEquals(1, panels.size)
    assertEquals(0.83f, panels[0].score, 0.0001f)
}
```

- [ ] **Step 2: Run, verify fail**

Run: `./gradlew :jvmTest --tests "com.panela.comiccutter.MlFilterTest"`
Expected: FAIL — `PanelRect` has (not yet) a `score` / compile error `no value passed for parameter score`.

- [ ] **Step 3: Implement** — `Panel.kt`:

```kotlin
/** Rectangular bounds of a detected panel within a page. [score] is the model confidence (1.0 for the geometric source). */
data class PanelRect(val x: Int, val y: Int, val width: Int, val height: Int, val score: Float = 1.0f) {
    val centerX: Int get() = x + width / 2
    val centerY: Int get() = y + height / 2
}
```

`MlFilter.kt` — change the last line of `apply`:

```kotlin
        return nms(kept).map { PanelRect(it.x, it.y, it.width, it.height, it.score) }
```

- [ ] **Step 4: Run, verify pass**

Run: `./gradlew :jvmTest --tests "com.panela.comiccutter.MlFilterTest"`
Expected: PASS (all existing MlFilter tests stay green).

- [ ] **Step 5: Commit**

```bash
git add src/commonMain/kotlin/com/panela/comiccutter/Panel.kt src/commonMain/kotlin/com/panela/comiccutter/MlFilter.kt src/commonTest/kotlin/com/panela/comiccutter/MlFilterTest.kt
git commit -m "feat(panel): carry model confidence into PanelRect.score" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 2: Score on `NormRect` + `PanelGeometry.normalize` passes it through

**Files:**
- Modify: `src/commonMain/kotlin/com/panela/comiccutter/PanelGeometry.kt` (`NormRect` + `normalize`)
- Test: `src/commonTest/kotlin/com/panela/comiccutter/PanelGeometryTest.kt`

**Interfaces:**
- Produces: `NormRect(left, top, width, height, score: Float = 1.0f)`; `PanelGeometry.normalize(panel, w, h)` sets `score = panel.score`.

- [ ] **Step 1: Failing test** — in `PanelGeometryTest.kt`:

```kotlin
@Test
fun normalize_carries_score() {
    val panel = PanelRect(x = 10, y = 20, width = 30, height = 40, score = 0.66f)
    val norm = PanelGeometry.normalize(panel, pageW = 100, pageH = 200)
    assertEquals(0.66f, norm.score, 0.0001f)
}
```

- [ ] **Step 2: Run, verify fail**

Run: `./gradlew :jvmTest --tests "com.panela.comiccutter.PanelGeometryTest"`
Expected: FAIL — `NormRect.score` does not exist.

- [ ] **Step 3: Implement** — `PanelGeometry.kt`:

```kotlin
data class NormRect(val left: Float, val top: Float, val width: Float, val height: Float, val score: Float = 1.0f) {
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
    fun contains(x: Float, y: Float): Boolean =
        x >= left && x < left + width && y >= top && y < top + height
}
```

Extend `normalize`:

```kotlin
    fun normalize(panel: PanelRect, pageW: Int, pageH: Int): NormRect =
        NormRect(
            left = panel.x.toFloat() / pageW,
            top = panel.y.toFloat() / pageH,
            width = panel.width.toFloat() / pageW,
            height = panel.height.toFloat() / pageH,
            score = panel.score,
        )
```

- [ ] **Step 4: Run, verify pass**

Run: `./gradlew :jvmTest --tests "com.panela.comiccutter.PanelGeometryTest"`
Expected: PASS (`FULL_PAGE` constant etc. use the default 1.0f, no break).

- [ ] **Step 5: Commit**

```bash
git add src/commonMain/kotlin/com/panela/comiccutter/PanelGeometry.kt src/commonTest/kotlin/com/panela/comiccutter/PanelGeometryTest.kt
git commit -m "feat(panel): carry score into NormRect via normalize" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 3: Release 0.4.0 (tag → JitPack)

**Files:**
- Modify: `build.gradle.kts` (root) — set `version` property to `0.4.0` (look for `version = \"0.3.1\"` or similar; if version comes only via tag, skip this step and only tag).

- [ ] **Step 1: Full test green**

Run: `./gradlew jvmTest`
Expected: PASS (all tests).

- [ ] **Step 2: Bump version (if declared in the build)**

Search: `grep -rn '0\.3\.1' build.gradle.kts` — if found, set to `0.4.0`.

- [ ] **Step 3: Commit + tag + push**

```bash
git add -A && git commit -m "chore(release): 0.4.0 — PanelRect/NormRect score" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
git tag 0.4.0
git push origin HEAD --tags
```

- [ ] **Step 4: Trigger the JitPack build**

Run: `curl -s "https://jitpack.io/com/github/Gabriel-Graf/ComicCutter/comic-cutter-jvm/0.4.0/comic-cutter-jvm-0.4.0.pom" -o /dev/null -w "%{http_code}\n"`
Expected: at first possibly `404`/`200` while JitPack builds; repeat until `200` (first build takes 1–3 min). Only then Phase 2 Task 4.

---

## Phase 2 — komga-reader (branch `feat/panel-confidence-config`)

### Task 4: Bump ComicCutter dependency to 0.4.0

**Files:**
- Modify: `app/build.gradle.kts:105-106`

**Interfaces:**
- Consumes: ComicCutter 0.4.0 from JitPack (Task 3).

- [ ] **Step 1: Change version**

```kotlin
implementation("com.github.Gabriel-Graf.ComicCutter:comic-cutter-jvm:0.4.0")
implementation("com.github.Gabriel-Graf.ComicCutter:comic-cutter-onnx-jvm:0.4.0") {
    exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime")
}
```

- [ ] **Step 2: Verify resolve**

Run: `./gradlew :app:dependencies --configuration releaseRuntimeClasspath 2>/dev/null | grep ComicCutter`
Expected: shows `...comic-cutter-jvm:0.4.0` and `...comic-cutter-onnx-jvm:0.4.0`.

- [ ] **Step 3: Commit**

```bash
git add app/build.gradle.kts
git commit -m "chore(deps): bump ComicCutter to 0.4.0 (panel score)" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 5: plugin-api — `FieldType.NUMBER` + `ConfigField` min/max/step + ABI bump

**Files:**
- Modify: `plugin-api/src/main/kotlin/com/komgareader/plugin/ConfigSchema.kt`
- Modify: `plugin-api/src/main/kotlin/com/komgareader/plugin/ColorPresetSpec.kt` (`PluginAbi.VERSION`)
- Test: `plugin-api/src/test/kotlin/com/komgareader/plugin/ConfigFieldTest.kt` (new; if `plugin-api` has no `src/test`, put it in the `:data` test set: `data/src/test/kotlin/com/komgareader/plugin/ConfigFieldTest.kt`)

**Interfaces:**
- Produces: `enum FieldType { TEXT, SECRET, URL, BOOL, NUMBER }`; `ConfigField(key, label, type, required=true, default="", min: Double? = null, max: Double? = null, step: Double? = null)`.

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.plugin

import kotlin.test.Test
import kotlin.test.assertEquals

class ConfigFieldTest {
    @Test
    fun number_field_carries_range() {
        val f = ConfigField("min_confidence", "Minimum confidence", FieldType.NUMBER, required = false, default = "0.25", min = 0.1, max = 1.0, step = 0.05)
        assertEquals(FieldType.NUMBER, f.type)
        assertEquals(0.1, f.min)
        assertEquals(1.0, f.max)
        assertEquals(0.05, f.step)
    }
}
```

- [ ] **Step 2: Run, verify fail**

Run: `./gradlew :plugin-api:test --tests "com.komgareader.plugin.ConfigFieldTest"` (or `:data:test`)
Expected: FAIL — `FieldType.NUMBER` and `min/max/step` do not exist.

- [ ] **Step 3: Implement** — `ConfigSchema.kt`:

```kotlin
data class ConfigField(
    /** Storage key in ServerConfig.extras or the plugincfg KV. */
    val key: String,
    /** Label provided by the plugin (already localized). */
    val label: String,
    val type: FieldType,
    val required: Boolean = true,
    val default: String = "",
    /** Only NUMBER: slider bounds/step. null for other types. */
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
)

enum class FieldType { TEXT, SECRET, URL, BOOL, NUMBER }
```

`ColorPresetSpec.kt` — bump ABI:

```kotlin
object PluginAbi {
    const val VERSION = 4        // was 3 — additive: NUMBER field type + data-only plugin config (DATA_CONFIG)
    const val MIN_SUPPORTED = 1
}
```

- [ ] **Step 4: Run, verify pass**

Run: `./gradlew :plugin-api:test --tests "com.komgareader.plugin.ConfigFieldTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add plugin-api/src/main/kotlin/com/komgareader/plugin/ConfigSchema.kt plugin-api/src/main/kotlin/com/komgareader/plugin/ColorPresetSpec.kt plugin-api/src/test
git commit -m "feat(plugin-api): NUMBER field type + ConfigField range, ABI 4" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 6: plugin-host — `DATA_CONFIG` key + reading the config asset

**Files:**
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt`
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredDataPlugin.kt` (`DataPluginInfo` + `configAssetName: String?`)
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt` (manifest scan reads `DATA_CONFIG`; new method `dataPluginConfigJson`)

**Interfaces:**
- Consumes: `DataPluginInfo` (existing).
- Produces: `PluginManifestKeys.DATA_CONFIG`; `DataPluginInfo(..., configAssetName: String?)`; `PluginHost.dataPluginConfigJson(packageName: String): String?` (reads the `DATA_CONFIG` asset resource-only, null if none declared/readable).

- [ ] **Step 1: Implement manifest key** — extend `PluginManifestKeys.kt`:

```kotlin
    /** Asset file name (relative to `assets/`) of an optional config schema (ConfigSchema JSON) for data-only plugins. */
    const val DATA_CONFIG = "com.komgareader.plugin.DATA_CONFIG"
```

- [ ] **Step 2: Extend `DataPluginInfo`** — `DiscoveredDataPlugin.kt`:

```kotlin
data class DataPluginInfo(
    val packageName: String,
    val category: PluginCategory,
    val abiVersion: Int,
    val assetName: String,
    val displayName: String,
    /** Asset name of the optional config schema (DATA_CONFIG), null if the plugin declares none. */
    val configAssetName: String? = null,
)
```

- [ ] **Step 3: Scan + reader in `PluginHost.kt`**

In `scanDataPluginManifests` (or `resolveDataPluginManifest`) also read the `DATA_CONFIG` meta and fill `DataPluginInfo.configAssetName` (add in the `discoverDataPluginInfos` mapping). Add a new method:

```kotlin
/**
 * Reads the optional config schema asset (DATA_CONFIG) of the installed data-only plugin
 * [packageName] as a JSON string — resource-only via `createPackageContext(pkg, 0)`, NO code.
 * null if the plugin declares no DATA_CONFIG or the asset is not readable.
 */
fun dataPluginConfigJson(packageName: String): String? {
    val info = discoverDataPluginInfos(PluginCategory.PANEL_MODEL)
        .firstOrNull { it.packageName == packageName } ?: return null
    val asset = info.configAssetName ?: return null
    return runCatching {
        context.createPackageContext(packageName, 0).assets.open(asset).bufferedReader().use { it.readText() }
    }.getOrNull()
}
```

> Note: `discoverDataPluginInfos(category)` filters by one category. For a generic variant across all categories, iterate — here PANEL_MODEL suffices (only plugin with config). If more come later: extend the signature `dataPluginConfigJson(pkg, category)`.

- [ ] **Step 4: Verify build**

Run: `./gradlew :plugin-host:compileReleaseKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/
git commit -m "feat(plugin-host): DATA_CONFIG asset key + dataPluginConfigJson reader" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 7: :data — `parseConfigSchema` (pure parser)

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/plugin/ConfigSchemaParser.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/plugin/ConfigSchemaParserTest.kt`

**Interfaces:**
- Consumes: `ConfigSchema`, `ConfigField`, `FieldType` (plugin-api).
- Produces: `fun parseConfigSchema(json: String): ConfigSchema?` (null on empty/broken; unknown `type` skipped; NUMBER reads `min/max/step` optionally).

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.data.plugin

import com.komgareader.plugin.FieldType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConfigSchemaParserTest {
    @Test
    fun parses_number_field_with_range() {
        val json = """{"fields":[{"key":"min_confidence","label":"Minimum confidence","type":"NUMBER","min":0.1,"max":1.0,"step":0.05,"default":"0.25"}]}"""
        val schema = parseConfigSchema(json)!!
        assertEquals(1, schema.fields.size)
        val f = schema.fields[0]
        assertEquals(FieldType.NUMBER, f.type)
        assertEquals("min_confidence", f.key)
        assertEquals(0.1, f.min); assertEquals(1.0, f.max); assertEquals(0.05, f.step)
        assertEquals("0.25", f.default)
    }

    @Test
    fun unknown_type_is_skipped() {
        val json = """{"fields":[{"key":"x","label":"X","type":"BOGUS"},{"key":"y","label":"Y","type":"BOOL"}]}"""
        val schema = parseConfigSchema(json)!!
        assertEquals(1, schema.fields.size)
        assertEquals("y", schema.fields[0].key)
    }

    @Test
    fun malformed_json_returns_null() {
        assertNull(parseConfigSchema("not json"))
    }

    @Test
    fun empty_fields_yields_empty_schema() {
        val schema = parseConfigSchema("""{"fields":[]}""")!!
        assertTrue(schema.fields.isEmpty())
    }
}
```

- [ ] **Step 2: Run, verify fail**

Run: `./gradlew :data:test --tests "com.komgareader.data.plugin.ConfigSchemaParserTest"`
Expected: FAIL — `parseConfigSchema` not defined.

- [ ] **Step 3: Implement** — `ConfigSchemaParser.kt`:

```kotlin
package com.komgareader.data.plugin

import com.komgareader.plugin.ConfigField
import com.komgareader.plugin.ConfigSchema
import com.komgareader.plugin.FieldType
import org.json.JSONObject

/**
 * Pure parser of a data-only plugin config schema (org.json, analogous to [parsePresetSpecs]).
 * Unknown/broken field types are skipped; `min/max/step` are only read for NUMBER.
 * Returns null on non-parseable JSON.
 */
fun parseConfigSchema(json: String): ConfigSchema? {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val arr = root.optJSONArray("fields") ?: return ConfigSchema(emptyList())
    val fields = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = runCatching { FieldType.valueOf(o.optString("type")) }.getOrNull() ?: continue
            val key = o.optString("key").ifEmpty { continue }
            add(
                ConfigField(
                    key = key,
                    label = o.optString("label", key),
                    type = type,
                    required = o.optBoolean("required", false),
                    default = o.optString("default", ""),
                    min = if (o.has("min")) o.optDouble("min") else null,
                    max = if (o.has("max")) o.optDouble("max") else null,
                    step = if (o.has("step")) o.optDouble("step") else null,
                ),
            )
        }
    }
    return ConfigSchema(fields)
}
```

- [ ] **Step 4: Run, verify pass**

Run: `./gradlew :data:test --tests "com.komgareader.data.plugin.ConfigSchemaParserTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/ConfigSchemaParser.kt data/src/test/kotlin/com/komgareader/data/plugin/ConfigSchemaParserTest.kt
git commit -m "feat(data): parseConfigSchema for data-only plugin config" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 8: SettingsRepository — `pluginConfig` get/set

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/repository/RoomSettingsRepositoryPluginConfigTest.kt`

**Interfaces:**
- Produces: `SettingsRepository.pluginConfig(pkg: String, key: String): Flow<String?>` and `suspend fun setPluginConfig(pkg: String, key: String, value: String)`. Room key = `plugincfg:<pkg>:<key>`.

- [ ] **Step 1: Failing test** (uses the repo's existing in-memory Room test setup for `SettingsDao`; if a fake-DAO variant exists, mirror it):

```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.SettingEntity
import com.komgareader.data.db.SettingsDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private class FakeSettingsDao : SettingsDao {
    val store = MutableStateFlow<Map<String, String>>(emptyMap())
    override fun observe(key: String): Flow<String?> = store.map { it[key] }
    override suspend fun put(entity: SettingEntity) { store.value = store.value + (entity.key to entity.value) }
    override suspend fun delete(key: String) { store.value = store.value - key }
}

class RoomSettingsRepositoryPluginConfigTest {
    @Test
    fun plugin_config_round_trips_under_namespaced_key() = runTest {
        val dao = FakeSettingsDao()
        val repo = RoomSettingsRepository(dao)
        val pkg = "com.komgareader.model.panel.yolo"
        assertNull(repo.pluginConfig(pkg, "min_confidence").let { flow -> flow.first() })
        repo.setPluginConfig(pkg, "min_confidence", "0.4")
        assertEquals("0.4", repo.pluginConfig(pkg, "min_confidence").first())
        assertEquals("0.4", dao.store.value["plugincfg:$pkg:min_confidence"])
    }
}
```

> If `RoomSettingsRepository` has further constructor parameters, fill them in the test with the existing fakes/defaults (see existing repo tests as template). Import `kotlinx.coroutines.flow.first`.

- [ ] **Step 2: Run, verify fail**

Run: `./gradlew :data:test --tests "com.komgareader.data.repository.RoomSettingsRepositoryPluginConfigTest"`
Expected: FAIL — `pluginConfig`/`setPluginConfig` missing.

- [ ] **Step 3: Implement** — `SettingsRepository.kt` (interface) add:

```kotlin
    /** Value of a plugin config field (data-only plugin config), null = not set. */
    fun pluginConfig(pkg: String, key: String): Flow<String?>
    suspend fun setPluginConfig(pkg: String, key: String, value: String)
```

`RoomSettingsRepository.kt` — implementation (key helper + methods):

```kotlin
override fun pluginConfig(pkg: String, key: String): Flow<String?> = dao.observe(pluginCfgKey(pkg, key))
override suspend fun setPluginConfig(pkg: String, key: String, value: String) =
    dao.put(SettingEntity(pluginCfgKey(pkg, key), value))
```

And in the `private companion object` (or as top-level private fun):

```kotlin
private fun pluginCfgKey(pkg: String, key: String) = "plugincfg:$pkg:$key"
```

- [ ] **Step 4: Run, verify pass**

Run: `./gradlew :data:test --tests "com.komgareader.data.repository.RoomSettingsRepositoryPluginConfigTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt data/src/test/kotlin/com/komgareader/data/repository/RoomSettingsRepositoryPluginConfigTest.kt
git commit -m "feat(settings): per-plugin config KV (plugincfg namespace)" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 9: PluginConfigForm — NUMBER → slider

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/PluginConfigForm.kt`

**Interfaces:**
- Consumes: `FieldType.NUMBER`, `ConfigField.min/max/step`.
- Produces: NUMBER fields render as a labeled slider; value held as string (e.g. `\"0.40\"`) in `state.values`. `rememberPluginFormState` default for NUMBER = `default` or `min` (or `\"0\"`).

- [ ] **Step 1: Default prefill for NUMBER** — in `rememberPluginFormState` extend the `initial` logic:

```kotlin
            val initial = field.default.ifEmpty {
                when (field.type) {
                    FieldType.BOOL -> "false"
                    FieldType.NUMBER -> (field.min ?: 0.0).toString()
                    else -> ""
                }
            }
```

- [ ] **Step 2: NUMBER branch in `PluginConfigField`** add (before the `FieldType.BOOL` branch):

```kotlin
        FieldType.NUMBER -> {
            val min = (field.min ?: 0.0).toFloat()
            val max = (field.max ?: 1.0).toFloat()
            val step = (field.step ?: 0.0).toFloat()
            val current = value.toFloatOrNull()?.coerceIn(min, max) ?: min
            val steps = if (step > 0f) (((max - min) / step).toInt() - 1).coerceAtLeast(0) else 0
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(field.label, style = MaterialTheme.typography.bodyLarge)
                    Text("%.2f".format(current), style = MaterialTheme.typography.bodyMedium)
                }
                androidx.compose.material3.Slider(
                    value = current,
                    onValueChange = { onValueChange("%.2f".format(it)) },
                    valueRange = min..max,
                    steps = steps,
                )
            }
        }
```

> E-Ink note: if the project has its own `EinkSlider` component (grep `fun EinkSlider` / slider usage in `SettingsContent.kt` for `webtoonOverlapPercent`), use that instead of `material3.Slider` to hit the flat E-Ink style. Signature (value, onValueChange, valueRange, steps) stays the same.

- [ ] **Step 3: Verify build**

Run: `./gradlew :app:compileReleaseKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/PluginConfigForm.kt
git commit -m "feat(ui): render NUMBER config field as slider" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 10: PluginsScreen — gear on PANEL_MODEL + config dialog

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt` (`DataPluginRow` with optional `onConfigure`; PANEL_MODEL branch)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt` (load schema + values + save)

**Interfaces:**
- Consumes: `PluginHost.dataPluginConfigJson`, `parseConfigSchema`, `SettingsRepository.pluginConfig/setPluginConfig`, `rememberPluginFormState`, `PluginConfigForm`.
- Produces: ViewModel API `fun configSchemaFor(pkg: String): ConfigSchema?`, `fun savedConfig(pkg: String): Map<String,String>` (or Flow), `suspend fun saveConfig(pkg: String, values: Map<String,String>)`; UI opens `EinkModal` with form.

- [ ] **Step 1: ViewModel — schema + persistence**

In `PluginsViewModel` add (Hilt-injected `pluginHost` + `settings` present/add):

```kotlin
/** Parsed config schema of the data-only plugin, or null if none declared. */
fun configSchemaFor(pkg: String): ConfigSchema? =
    pluginHost.dataPluginConfigJson(pkg)?.let { parseConfigSchema(it) }

/** Currently saved values (or default from the schema) per field. */
suspend fun savedConfig(pkg: String, schema: ConfigSchema): Map<String, String> =
    schema.fields.associate { f -> f.key to (settings.pluginConfig(pkg, f.key).first() ?: f.default) }

suspend fun saveConfig(pkg: String, values: Map<String, String>) {
    values.forEach { (k, v) -> settings.setPluginConfig(pkg, k, v) }
}
```

- [ ] **Step 2: `DataPluginRow` — optional gear**

Extend the signature and render the gear only when the callback is present:

```kotlin
private fun DataPluginRow(
    title: String,
    typeLabel: String,
    abiLabel: String,
    abiVersion: Int,
    uninstallLabel: String,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    configureLabel: String? = null,
    onConfigure: (() -> Unit)? = null,
) {
    // ... unchanged row structure up to before the delete IconButton ...
        IconButton(onClick = onInfo) {
            Icon(AppIcons.Info, contentDescription = s.pluginInfo, modifier = Modifier.size(22.dp))
        }
        if (onConfigure != null) {
            IconButton(onClick = onConfigure) {
                Icon(AppIcons.Settings, contentDescription = configureLabel ?: s.pluginConfigure, modifier = Modifier.size(22.dp))
            }
        }
        IconButton(onClick = onUninstall) {
            Icon(AppIcons.Delete, contentDescription = uninstallLabel, modifier = Modifier.size(22.dp))
        }
}
```

- [ ] **Step 3: PANEL_MODEL branch — wire gear + dialog state**

Hold a dialog state in the composable and check the schema in the PANEL_MODEL branch:

```kotlin
var configTarget by remember { mutableStateOf<Pair<String, ConfigSchema>?>(null) }
// ... inside PluginKind.PANEL_MODEL -> panelModelFor(...) { model ->
val schema = remember(model.packageName) { viewModel.configSchemaFor(model.packageName) }
DataPluginRow(
    title = model.displayName,
    typeLabel = s.pluginTabPanelModelLabel,
    abiLabel = s.pluginAbiLabel,
    abiVersion = model.abiVersion,
    uninstallLabel = s.pluginUninstall,
    onInfo = { viewModel.openInfoForInstalled(item) },
    onUninstall = { uninstall(model.packageName) },
    configureLabel = s.pluginConfigure,
    onConfigure = if (schema != null && schema.fields.isNotEmpty()) {
        { configTarget = model.packageName to schema }
    } else null,
)
```

- [ ] **Step 4: Config dialog (EinkModal + PluginConfigForm)**

At the end of the composable (after the list):

```kotlin
configTarget?.let { (pkg, schema) ->
    val scope = rememberCoroutineScope()
    val formState = rememberPluginFormState(schema)
    LaunchedEffect(pkg) {
        viewModel.savedConfig(pkg, schema).forEach { (k, v) -> formState.values[k] = v }
    }
    EinkModal(
        title = s.pluginConfigure,
        confirmEnabled = formState.isValid,
        onConfirm = { scope.launch { viewModel.saveConfig(pkg, formState.snapshot()); configTarget = null } },
        onDismiss = { configTarget = null },
    ) {
        PluginConfigForm(formState)
    }
}
```

> Mirror the `EinkModal` signature on the existing call in `PluginsScreen`/`SettingsContent` (parameter names `title`/`confirmEnabled`/`onConfirm`/`onDismiss` may need adjusting). `s.pluginConfigure` already exists (from `PluginRow`).

- [ ] **Step 5: Verify build**

Run: `./gradlew :app:compileReleaseKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt
git commit -m "feat(plugins): gear + config dialog for data-only plugins with schema" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 11: PanelSourceProvider — read confidence + invalidation

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/PanelSourceProvider.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/reader/PanelSourceProviderConfidenceTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository.pluginConfig`, `MlFilter`.
- Produces: read `min_confidence` (default 0.25) flows into `MlFilter.minScore`; cache invalidated when the read value differs from the last built one.

- [ ] **Step 1: Failing test** (with MockK `PluginHost` + fake/mock `SettingsRepository`; tests the pure confidence resolution via an extracted function):

```kotlin
package com.komgareader.app.ui.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class PanelSourceProviderConfidenceTest {
    @Test
    fun parses_stored_confidence_with_default_fallback() {
        assertEquals(0.25f, resolveMinConfidence(null))
        assertEquals(0.4f, resolveMinConfidence("0.40"))
        assertEquals(0.25f, resolveMinConfidence("garbage"))
    }
}
```

- [ ] **Step 2: Run, verify fail**

Run: `./gradlew :app:testReleaseUnitTest --tests "com.komgareader.app.ui.reader.PanelSourceProviderConfidenceTest"`
Expected: FAIL — `resolveMinConfidence` missing.

- [ ] **Step 3: Implement** — `PanelSourceProvider.kt`:

```kotlin
private const val PANEL_YOLO_PKG = "com.komgareader.model.panel.yolo"
internal const val DEFAULT_MIN_CONFIDENCE = 0.25f

/** Parses the stored confidence string; default [DEFAULT_MIN_CONFIDENCE] on null/invalid. */
internal fun resolveMinConfidence(stored: String?): Float =
    stored?.toFloatOrNull()?.takeIf { it in 0f..1f } ?: DEFAULT_MIN_CONFIDENCE
```

Adjust `build()` + cache invalidation:

```kotlin
    @Volatile private var cached: PanelSource? = null
    @Volatile private var cachedConfidence: Float = -1f

    suspend fun current(): PanelSource {
        val conf = resolveMinConfidence(settings.pluginConfig(PANEL_YOLO_PKG, "min_confidence").first())
        cached?.let { if (conf == cachedConfidence) return it }
        val source = build(conf)
        cached = source
        cachedConfidence = conf
        return source
    }

    private suspend fun build(minConfidence: Float): PanelSource {
        if (!settings.useMlDetection.first()) return GeometricPanelSource()
        val bytes = pluginHost.binaryDataPluginBytes(PluginCategory.PANEL_MODEL) ?: return GeometricPanelSource()
        return runCatching {
            MlPanelSource(OnnxModelRunner(bytes), MlFilter(minConfidence, 0.7f, 0.0f, null))
        }.getOrDefault(GeometricPanelSource())
    }
```

> Important: the reader caches panels per page (`panelCache` in `ComicReaderViewModel.loadPanels`). For a changed confidence to take effect, the panel cache must be cleared on reader (re-)entry OR the provider must deliver the changed source and the VM discard the cache. Minimal solution: in `ComicReaderViewModel` at start (`init`/first `loadPanels`) the source is fresh anyway; for runtime change add a doc note "reopen the app reader". (No additional cache-invalidation path in scope.)

- [ ] **Step 4: Run, verify pass**

Run: `./gradlew :app:testReleaseUnitTest --tests "com.komgareader.app.ui.reader.PanelSourceProviderConfidenceTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/PanelSourceProvider.kt app/src/test/kotlin/com/komgareader/app/ui/reader/PanelSourceProviderConfidenceTest.kt
git commit -m "feat(reader): read min_confidence from plugin config (default 0.25)" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 12: Debug overlay — panel number + score

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt` (overlay block ~lines 173-186)

**Interfaces:**
- Consumes: `state.currentPanels: List<NormRect>` with now-present `score` (ComicCutter 0.4.0, Task 2/4).

- [ ] **Step 1: Extend the overlay block** — draw text per panel at top-left. Inside the `Canvas` block (Compose `drawText` needs a `TextMeasurer`):

```kotlin
if (showOverlay && !state.zoomed && state.currentPanels.isNotEmpty()) {
    val textMeasurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        val stroke = Stroke(width = 9f)
        state.currentPanels.forEachIndexed { i, p ->
            val tl = Offset(offX + p.left * contentW, offY + p.top * contentH)
            drawRect(
                color = Color(0xFF00C800),
                topLeft = tl,
                size = Size(p.width * contentW, p.height * contentH),
                style = stroke,
            )
            val label = "#${i + 1}  ${"%.2f".format(p.score)}"
            val measured = textMeasurer.measure(label)
            drawRect(color = Color(0xCC000000), topLeft = tl, size = Size(measured.size.width + 12f, measured.size.height + 8f))
            drawText(measured, color = Color.White, topLeft = Offset(tl.x + 6f, tl.y + 4f))
        }
    }
}
```

Add imports: `androidx.compose.ui.text.rememberTextMeasurer`, `androidx.compose.ui.graphics.drawscope.drawText` (or `androidx.compose.ui.text.drawText`).

- [ ] **Step 2: Verify build**

Run: `./gradlew :app:compileReleaseKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt
git commit -m "feat(reader): show panel index + confidence in debug overlay" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 13: Misdetection sidecar — pure JSON building

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/MisdetectionSidecar.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/reader/MisdetectionSidecarTest.kt`

**Interfaces:**
- Consumes: `NormRect` (ComicCutter).
- Produces: `fun misdetectionSidecarJson(panels: List<NormRect>, imageW: Int, imageH: Int): String` (pixel-space, mllabeltool prediction format).

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.app.ui.reader

import com.panela.comiccutter.NormRect
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals

class MisdetectionSidecarTest {
    @Test
    fun serializes_panels_to_pixel_space_items() {
        val panels = listOf(NormRect(left = 0.1f, top = 0.2f, width = 0.3f, height = 0.4f, score = 0.83f))
        val json = misdetectionSidecarJson(panels, imageW = 1000, imageH = 2000)
        val items = JSONObject(json).getJSONArray("items")
        assertEquals(1, items.length())
        val box = items.getJSONObject(0).getJSONArray("box")
        assertEquals(100, box.getInt(0)); assertEquals(400, box.getInt(1))
        assertEquals(300, box.getInt(2)); assertEquals(800, box.getInt(3))
        assertEquals("panel", items.getJSONObject(0).getString("label"))
        assertEquals(0.83, items.getJSONObject(0).getDouble("score"), 0.0001)
    }
}
```

- [ ] **Step 2: Run, verify fail**

Run: `./gradlew :app:testReleaseUnitTest --tests "com.komgareader.app.ui.reader.MisdetectionSidecarTest"`
Expected: FAIL — `misdetectionSidecarJson` missing.

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.app.ui.reader

import com.panela.comiccutter.NormRect
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Builds the mllabeltool prediction sidecar (pixel-space) for the currently detected (wrong) panels.
 * Format: { "items": [ { "box": [x,y,w,h], "label": "panel", "score": <float> } ] }.
 */
fun misdetectionSidecarJson(panels: List<NormRect>, imageW: Int, imageH: Int): String {
    val items = JSONArray()
    panels.forEach { p ->
        val box = JSONArray().apply {
            put((p.left * imageW).roundToInt())
            put((p.top * imageH).roundToInt())
            put((p.width * imageW).roundToInt())
            put((p.height * imageH).roundToInt())
        }
        items.put(JSONObject().put("box", box).put("label", "panel").put("score", p.score.toDouble()))
    }
    return JSONObject().put("items", items).toString()
}
```

- [ ] **Step 4: Run, verify pass**

Run: `./gradlew :app:testReleaseUnitTest --tests "com.komgareader.app.ui.reader.MisdetectionSidecarTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/MisdetectionSidecar.kt app/src/test/kotlin/com/komgareader/app/ui/reader/MisdetectionSidecarTest.kt
git commit -m "feat(reader): pure misdetection sidecar JSON builder" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 14: Settings — SAF tree folder for misdections

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt` (`misdetectionDir` Flow + setter)
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt` (key + impl)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt` (picker row)
- Modify: the accompanying settings ViewModel (call setter)

**Interfaces:**
- Produces: `SettingsRepository.misdetectionDir: Flow<String?>`, `suspend fun setMisdetectionDir(uri: String?)`. Room key `misdetection_dir`.

- [ ] **Step 1: Extend repository** — interface:

```kotlin
    /** SAF tree URI of the misdetection capture folder, null = not set (button hidden). */
    val misdetectionDir: Flow<String?>
    suspend fun setMisdetectionDir(uri: String?)
```

`RoomSettingsRepository.kt`:

```kotlin
// in companion: const val KEY_MISDETECTION_DIR = "misdetection_dir"
override val misdetectionDir: Flow<String?> = dao.observe(KEY_MISDETECTION_DIR)
override suspend fun setMisdetectionDir(uri: String?) {
    if (uri == null) dao.delete(KEY_MISDETECTION_DIR) else dao.put(SettingEntity(KEY_MISDETECTION_DIR, uri))
}
```

- [ ] **Step 2: Settings UI picker row** — in `SettingsContent.kt` analogous to the screensaver picker (line 585), but **OpenDocumentTree**:

```kotlin
val ctx = LocalContext.current
val misdetectionUri by viewModel.misdetectionDir.collectAsState(initial = null)
val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
    if (uri != null) {
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        viewModel.setMisdetectionDir(uri.toString())
    }
}
// Row: label + current folder name + "Choose"/"Remove" buttons:
//   treePicker.launch(null)           // choose
//   viewModel.setMisdetectionDir(null) // remove
```

Add strings (`StringsDe`/`StringsEn`): `misdetectionDirLabel`, `misdetectionDirPick`, `misdetectionDirClear` (E-Ink terse). `MapBackedStrings` is not affected here (only if language-plugin parity is tested — then regenerate after the string extension).

- [ ] **Step 3: ViewModel** — pass through the `misdetectionDir` flow + delegate `setMisdetectionDir(uri)` to `settings`.

- [ ] **Step 4: Verify build**

Run: `./gradlew :app:compileReleaseKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add domain/ data/ app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt app/src/main/kotlin/com/komgareader/app/i18n/
git commit -m "feat(settings): SAF tree picker for misdetection capture dir" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 15: Reader overlay — capture button + file writing

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/MisdetectionWriter.kt` (SAF I/O, shell)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicPageLoader.kt` (public `loadFullBitmap`)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderViewModel.kt` (capture action)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt` (icon button in `actions`)

**Interfaces:**
- Consumes: `misdetectionSidecarJson` (Task 13), `SettingsRepository.misdetectionDir`, `ComicPageLoader`, `state.currentPanels`.
- Produces: `ComicPageLoader.loadFullBitmap(pageImage: SourceImage): Bitmap?`; `MisdetectionWriter.write(treeUri, baseName, bitmap, sidecarJson): Boolean`; `ComicReaderViewModel.captureMisdetection()` trigger + a `Flow`/event for snackbar.

- [ ] **Step 1: `loadFullBitmap`** — in `ComicPageLoader` additionally expose the private `decode` publicly:

```kotlin
/** Full (not downscaled) page bitmap — for misdetection capture. */
suspend fun loadFullBitmap(pageImage: SourceImage): Bitmap? = decode(pageImage)
```

- [ ] **Step 2: `MisdetectionWriter`** (SAF shell):

```kotlin
package com.komgareader.app.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes page image (PNG) + sidecar JSON into the SAF tree folder. Collision-safe (_2, _3…). */
class MisdetectionWriter(private val context: Context) {
    suspend fun write(treeUri: String, baseName: String, bitmap: Bitmap, sidecarJson: String): Boolean =
        withContext(Dispatchers.IO) {
            val dir = DocumentFile.fromTreeUri(context, Uri.parse(treeUri)) ?: return@withContext false
            val name = uniqueBase(dir, baseName)
            val png = dir.createFile("image/png", "$name.png") ?: return@withContext false
            context.contentResolver.openOutputStream(png.uri)?.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            } ?: return@withContext false
            val side = dir.createFile("application/json", "$name.png.json") ?: return@withContext true
            context.contentResolver.openOutputStream(side.uri)?.use { it.write(sidecarJson.toByteArray()) }
            true
        }

    private fun uniqueBase(dir: DocumentFile, base: String): String {
        if (dir.findFile("$base.png") == null) return base
        var i = 2
        while (dir.findFile("${base}_$i.png") != null) i++
        return "${base}_$i"
    }
}
```

> Sidecar is named `<name>.png.json` — mllabeltool label convention (`image.jpg.json`). If mllabeltool expects `<name>.json` instead, adjust here (see plugin README, Task 16).

- [ ] **Step 3: ViewModel capture** — in `ComicReaderViewModel`:

```kotlin
private val _captureEvent = MutableSharedFlow<Boolean>()  // true = ok, false = error
val captureEvent: SharedFlow<Boolean> = _captureEvent

fun captureMisdetection() {
    viewModelScope.launch {
        val dir = settings.misdetectionDir.first()
        if (dir == null) { _captureEvent.emit(false); return@launch }
        val page = position.value.page  // current page (adapt to existing state field)
        val bmp = loader.loadFullBitmap(pages[page]) ?: run { _captureEvent.emit(false); return@launch }
        val panels = panelCache[page].orEmpty()
        val sidecar = misdetectionSidecarJson(panels, bmp.width, bmp.height)
        val base = "${bookRemoteId}_p${page + 1}".replace(Regex("[^A-Za-z0-9_-]"), "_")
        val ok = writer.write(dir, base, bmp, sidecar)
        _captureEvent.emit(ok)
    }
}
```

> Adapt `writer: MisdetectionWriter`, `settings`, `loader`, `pages`, `panelCache`, `bookRemoteId`, `position` to the really existing VM fields (see `loadPanels` context). Construct `MisdetectionWriter` via Hilt or with `@ApplicationContext`.

- [ ] **Step 4: Capture icon in the reader overlay** — in `ComicReaderScreen.kt` `actions` block (only visible when folder is set):

```kotlin
val misdetectionDir by comicVm.misdetectionDir.collectAsState(initial = null)
LaunchedEffect(Unit) {
    comicVm.captureEvent.collect { ok ->
        // Snackbar/Toast: ok ? s.misdetectionCaptured : s.misdetectionCaptureFailed
    }
}
// inside actions = { ... }:
if (misdetectionDir != null) {
    IconButton(onClick = { comicVm.captureMisdetection() }) {
        Icon(AppIcons.Download, contentDescription = s.misdetectionCapture, tint = Color.White)
    }
}
```

Add strings: `misdetectionCapture`, `misdetectionCaptured`, `misdetectionCaptureFailed`. Pass `comicVm.misdetectionDir` through as a Flow in the VM from `settings.misdetectionDir`. Icon: existing `AppIcons.Download` (or a more fitting existing icon).

- [ ] **Step 5: Verify build**

Run: `./gradlew :app:compileReleaseKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/
git commit -m "feat(reader): capture misdetected page (image + sidecar) to SAF dir" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

### Task 16 (komga-reader): Full test + pull docs along

**Files:**
- Modify: `docs/superpowers/specs/2026-06-17-panel-confidence-config-and-capture-design.md` (status → built) and possibly an `architecture-seams.md` note.

- [ ] **Step 1: Full test run**

Run: `./gradlew :plugin-api:test :data:test :app:testReleaseUnitTest`
Expected: PASS (all new + existing tests).

- [ ] **Step 2: App builds**

Run: `./gradlew :app:assembleRelease`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Docs status + commit**

```bash
git add docs/
git commit -m "docs: mark panel-confidence-config built; seam note" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

## Phase 3 — KomgaReaderPlugins (repo: `~/Documents/Projekte/KomgaReaderPlugins`, plugin)

### Task 17: `komga-panel-model-yolo` — config.json + manifest + repo.json + README

**Files:**
- Create: `komga-panel-model-yolo/src/main/assets/config.json`
- Modify: `komga-panel-model-yolo/src/main/AndroidManifest.xml` (`DATA_CONFIG` meta + `ABI_VERSION` → 4, `versionCode`/`versionName` bump)
- Modify: `komga-panel-model-yolo/build.gradle.kts` (`versionCode`/`versionName` bump)
- Modify: `repo.json` (panel plugin entry: ABI 4, new version) — **note:** the panel plugin is currently possibly not listed in `repo.json`; if not, add an entry analogous to fonts.
- Create: `komga-panel-model-yolo/README.md` (capture→mllabeltool→retrain loop, data provenance)

- [ ] **Step 1: `config.json`**

```json
{
  "fields": [
    {
      "key": "min_confidence",
      "label": "Minimum confidence",
      "type": "NUMBER",
      "min": 0.1,
      "max": 1.0,
      "step": 0.05,
      "default": "0.25"
    }
  ]
}
```

- [ ] **Step 2: Manifest** — add meta, raise ABI:

```xml
        <meta-data android:name="com.komgareader.plugin.DATA_CATEGORY" android:value="PANEL_MODEL" />
        <meta-data android:name="com.komgareader.plugin.DATA_ASSET" android:value="best.int8.onnx" />
        <meta-data android:name="com.komgareader.plugin.DATA_CONFIG" android:value="config.json" />
        <meta-data android:name="com.komgareader.plugin.ABI_VERSION" android:value="4" />
```

- [ ] **Step 3: Bump versions** — `build.gradle.kts` `versionCode = 2`, `versionName = \"0.3.0\"` (or repo convention). `repo.json` panel entry: `abiVersion: 4`, new `versionCode`/`versionName`.

- [ ] **Step 4: README** — document the loop (data provenance duty, global rule):

```markdown
# YOLO Panel Model

Data-only plugin: ships the INT8 ONNX panel detection model + a config schema
(`config.json`) for the minimum confidence (slider 0.1–1.0, default 0.25).

## Misdetection → retraining loop
1. Reader: capture button in the comic overlay (set folder in Settings) → copies page
   (`<series>_pN.png`) + sidecar (`<…>.png.json`, mllabeltool prediction format) into the SAF folder.
2. PC: `mllabeltool` opens the folder → sidecar = prediction baseline → correct → export YOLO txt.
3. `komga-yolo-spike`: train (YOLO11) + INT8 quantize → new `best.int8.onnx` → replace here, bump version.

## Data provenance
Model trained on Golden-Age PD comics (archive.org) + NAS samples; INT8-QDQ quantized.
See `komga-yolo-spike` / `mllabeltool/models/yolo_v3/README.md`.
```

- [ ] **Step 5: Plugin builds**

Run: `cd ~/Documents/Projekte/KomgaReaderPlugins && ./gradlew :komga-panel-model-yolo:assembleDebug`
Expected: BUILD SUCCESSFUL; APK contains `assets/config.json` + `assets/best.int8.onnx`.

- [ ] **Step 6: Commit**

```bash
git add komga-panel-model-yolo/ repo.json
git commit -m "feat(panel-yolo): config.json (min_confidence) + DATA_CONFIG meta, ABI 4" -m "Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

## Self-review note

- **Spec coverage:** confidence slider (Task 5,7,9,10,11,17) ✓; gear on data plugin (Task 6,10) ✓; overlay index+score (Task 1,2,12) ✓; capture image+sidecar (Task 13,15) ✓; SAF path configurable (Task 14) ✓; ComicCutter score release (Task 1–4) ✓; plugin declaration (Task 17) ✓.
- **Dependency order:** Phase 1 (ComicCutter release) MUST be done + on JitPack before Task 4. Task 12 needs Task 4 (`NormRect.score`). Task 15 needs Task 13+14. Task 17 is independent (can run in parallel), but only goes live with Task 6/7/10.
- **Type consistency:** `resolveMinConfidence`, `parseConfigSchema`, `pluginConfig`/`setPluginConfig`, `misdetectionSidecarJson`, `dataPluginConfigJson`, `loadFullBitmap`, `MisdetectionWriter.write` named identically throughout.
- **Known adaptation points (no placeholders, but check repo reality):** exact `EinkModal`/settings-ViewModel signatures, existing slider component, `ComicReaderViewModel` field names (`position`/`bookRemoteId`/`panelCache`) — when implementing, mirror them to the really existing code (files are named in the tasks).
