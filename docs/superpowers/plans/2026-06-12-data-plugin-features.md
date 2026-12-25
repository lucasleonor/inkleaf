# Data-Plugin Features Implementation Plan (Spec 2)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Three features on top of the data-plugin foundation: (A) source plugin in the "add server" selector, (B) reader-preset plugins (`READER_PRESET`), (C) language plugins (`LANGUAGE`, es/fr/it) via runtime override.

**Architecture:** Follows the **plugin-domain recipe**: every data-only category = pure parser (`:data`) + importer/apply (host owns the logic) + home UI with a guaranteed default (never `null`). Discovery runs on the foundation (`PluginHost.discoverDataPlugins(category)`), no discovery rework. Feature A passes no concrete source type into the VM (seam A). E-Ink invariants stay host-enforced.

**Tech Stack:** Kotlin, Compose, Hilt, Room (no new table), org.json, JUnit/kotlin.test, AndroidJUnit4.

**Worktree:** `/home/gabriel/Documents/Projekte/komga-reader-json-plugins` (branch `feat/json-data-plugins`). All paths relative; all `git`/`./gradlew` from there. The foundation (Spec 1) is already built (`PluginCategory`, `discoverDataPlugins`, `DiscoveredDataPlugin`, `resolveDataPluginManifest`).

---

## File Structure

**New (code):**
- `domain/src/main/kotlin/com/komgareader/domain/model/ReaderPreset.kt` — `ReaderPreset` + `ReaderPresetOverrides`
- `domain/src/main/kotlin/com/komgareader/domain/usecase/ApplyReaderPreset.kt` — pure apply order (which setters)
- `data/src/main/kotlin/com/komgareader/data/plugin/ReaderPresetParser.kt` — `parseReaderPresetSpecs`
- `data/src/main/kotlin/com/komgareader/data/plugin/LanguageSpecParser.kt` — `LanguageSpec` + `parseLanguageSpec`
- `app/src/main/kotlin/com/komgareader/app/i18n/MapBackedStrings.kt` — runtime-override `Strings`
- `app/src/main/kotlin/com/komgareader/app/i18n/LanguageResolver.kt` — code → active `Strings`
- `app/src/main/kotlin/com/komgareader/app/ui/plugins/AddPluginSourceFlow.kt` — shared plugin-add flow (extracted)
- Tests: `LanguageSpecParserTest`, `ReaderPresetParserTest`, `ApplyReaderPresetTest` (`:data`/`domain` test), `MapBackedStringsTest` (`app` unit), E2Es in `app/src/androidTest/.../ci/`

**Changed:**
- `app/.../i18n/Strings.kt` — new UI strings (interface + StringsDe + StringsEn)
- `app/.../MainActivity.kt` — active `Strings` via `LanguageResolver`
- `app/.../data/PluginCatalog.kt` — discovery `languagePlugins` + `readerPresetPlugins`
- `app/.../ui/settings/SettingsViewModel.kt` — `availableLanguages`, `applyReaderPreset`, `readerPresets`
- `app/.../ui/settings/SettingsContent.kt` — language picker (dynamic), "apply preset" row, "plugin" segment
- `app/.../ui/plugins/PluginsViewModel.kt` + `PluginsScreen.kt` — hub shows Language/ReaderPreset, `PluginKind` extended
- `.claude/rules/architecture-seams.md` — pull actual state along (docs-match-code)

**Deliverables `/plugins/`:** `komga-lang-es`, `komga-lang-fr`, `komga-lang-it`, `komga-reader-preset-eink` (each from `_template-data/`).

---

### Task 1: New UI strings (interface + DE + EN)

Fixes the final key set **before** `MapBackedStrings` is generated. All new visible strings of the three features.

**Files:** Modify `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt` (interface block, `StringsDe`, `StringsEn`).

- [ ] **Step 1: Add to the `Strings` interface** (at the end of the interface block, before the closing `}` at ~line 299):

```kotlin
    // Feature A — source plugin in the add-server selector
    val serverKindPlugin: String
    val addServerSelectPlugin: String
    val addServerNoSourcePlugins: String
    // Feature B — reader preset
    val readerPresetApply: String
    val readerPresetNone: String
    val readerPresetConfirmTitle: String
    fun readerPresetConfirmBody(name: String): String
    // Feature C — language
    val languagePluginInstalledHint: String
```

- [ ] **Step 2: Add the German overrides to `StringsDe`** (at the end of the `StringsDe` object):

```kotlin
    override val serverKindPlugin = "Plugin"
    override val addServerSelectPlugin = "Choose source plugin"
    override val addServerNoSourcePlugins = "No source plugins installed — add one in the Plugins tab."
    override val readerPresetApply = "Apply preset"
    override val readerPresetNone = "No reader presets installed"
    override val readerPresetConfirmTitle = "Apply preset?"
    override fun readerPresetConfirmBody(name: String) = ""$name" overwrites the affected reader settings."
    override val languagePluginInstalledHint = "Installed via plugin"
```

- [ ] **Step 3: Add the English overrides to `StringsEn`** (at the end of the `StringsEn` object):

```kotlin
    override val serverKindPlugin = "Plugin"
    override val addServerSelectPlugin = "Choose source plugin"
    override val addServerNoSourcePlugins = "No source plugins installed — add one in the Plugins tab."
    override val readerPresetApply = "Apply preset"
    override val readerPresetNone = "No reader presets installed"
    override val readerPresetConfirmTitle = "Apply preset?"
    override fun readerPresetConfirmBody(name: String) = "\"$name\" overwrites the affected reader settings."
    override val languagePluginInstalledHint = "Installed via plugin"
```

- [ ] **Step 4: Verify it compiles** (compile-time DE/EN parity is enforced by the interface):

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "feat(i18n): add UI strings for plugin-source/reader-preset/language features"
```

---

### Task 2: Reader-preset parser + domain + apply

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/ReaderPreset.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/usecase/ApplyReaderPreset.kt`
- Create: `data/src/main/kotlin/com/komgareader/data/plugin/ReaderPresetParser.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/plugin/ReaderPresetParserTest.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/ApplyReaderPresetTest.kt`

- [ ] **Step 1: Write the failing parser test** (`ReaderPresetParserTest.kt`)

```kotlin
package com.komgareader.data.plugin

import com.komgareader.domain.model.ReaderPreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderPresetParserTest {
    private val abi = 2

    @Test fun parsesPartialPreset() {
        val json = """
            [{"abiVersion":2,"name":"Comfortable novel",
              "settings":{"novelFontSizeEm":1.2,"novelLineHeight":1.4,"novelMarginPreset":"WIDE"}}]
        """.trimIndent()
        val presets = parseReaderPresetSpecs(json, abi)
        assertEquals(1, presets!!.size)
        val p = presets.single()
        assertEquals("Comfortable novel", p.name)
        assertEquals(1.2f, p.overrides.novelFontSizeEm)
        assertEquals(1.4f, p.overrides.novelLineHeight)
        assertEquals("WIDE", p.overrides.novelMarginPreset)
        assertNull(p.overrides.displayMode)        // not set → null
        assertNull(p.overrides.webtoonOverlapPercent)
    }

    @Test fun parsesAllFields() {
        val json = """
            [{"abiVersion":2,"name":"Full","settings":{
              "displayMode":"EINK","deviceManagedRefresh":false,"webtoonOverlapPercent":30,
              "novelFontSizeEm":1.0,"novelLineHeight":1.0,"novelMarginPreset":"NORMAL",
              "novelFontFamily":"DejaVu Sans","novelTextAlign":"JUSTIFY","novelHyphenationLang":"de",
              "novelFontWeight":400,"guidedPanelOverlay":true}}]
        """.trimIndent()
        val o = parseReaderPresetSpecs(json, abi)!!.single().overrides
        assertEquals("EINK", o.displayMode)
        assertEquals(false, o.deviceManagedRefresh)
        assertEquals(30, o.webtoonOverlapPercent)
        assertEquals(400, o.novelFontWeight)
        assertEquals(true, o.guidedPanelOverlay)
    }

    @Test fun skipsEntryWithoutName() {
        val json = """[{"settings":{"novelFontSizeEm":1.0}}]"""
        assertTrue(parseReaderPresetSpecs(json, abi)!!.isEmpty())
    }

    @Test fun nullWhenNotArray() {
        assertNull(parseReaderPresetSpecs("{}", abi))
    }

    @Test fun emptyArrayParsesToEmptyList() {
        assertEquals(emptyList(), parseReaderPresetSpecs("[]", abi))
    }

    @Test fun ignoresUnknownAndWrongTypeKeys() {
        val json = """[{"name":"X","settings":{"bogus":1,"novelFontSizeEm":"notanumber","novelLineHeight":1.3}}]"""
        val o = parseReaderPresetSpecs(json, abi)!!.single().overrides
        assertNull(o.novelFontSizeEm)              // wrong type → skipped
        assertEquals(1.3f, o.novelLineHeight)
    }
}
```

- [ ] **Step 2: Run, expect FAIL** (types undefined)

Run: `./gradlew :data:test --tests "com.komgareader.data.plugin.ReaderPresetParserTest"`
Expected: FAIL (compile error — `ReaderPreset`/`parseReaderPresetSpecs` missing).

- [ ] **Step 3: Create `ReaderPreset.kt`** (domain)

```kotlin
package com.komgareader.domain.model

/**
 * A named **partial** snapshot of reader settings (data-only plugin category READER_PRESET).
 * Every field is nullable — `null` = NOT set by the preset, left untouched on apply.
 * Generic, source-/device-neutral field names (mirror the SettingsRepository setters).
 */
data class ReaderPresetOverrides(
    val displayMode: String? = null,
    val deviceManagedRefresh: Boolean? = null,
    val webtoonOverlapPercent: Int? = null,
    val novelFontSizeEm: Float? = null,
    val novelLineHeight: Float? = null,
    val novelMarginPreset: String? = null,
    val novelFontFamily: String? = null,
    val novelTextAlign: String? = null,
    val novelHyphenationLang: String? = null,
    val novelFontWeight: Int? = null,
    val guidedPanelOverlay: Boolean? = null,
)

data class ReaderPreset(
    val name: String,
    val abiVersion: Int,
    val overrides: ReaderPresetOverrides,
)
```

- [ ] **Step 4: Create `ReaderPresetParser.kt`** (`:data`)

```kotlin
package com.komgareader.data.plugin

import com.komgareader.domain.model.ReaderPreset
import com.komgareader.domain.model.ReaderPresetOverrides
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses a JSON array of named reader-preset entries (data-only plugin category READER_PRESET)
 * into [ReaderPreset]. Pure — no Android/I/O; the JSON comes from the host as a string. `null` if the
 * top level is not an array. Entries without `name` are skipped. In the `settings` object,
 * unknown or wrongly-typed keys are skipped (valid ones remain) → robust partial snapshots.
 *
 * If an entry lacks `abiVersion`, it inherits the [manifestAbi] declared in the manifest. ABI/value
 * validation on apply is the UI's/host's business (setters clamp themselves).
 */
fun parseReaderPresetSpecs(json: String, manifestAbi: Int): List<ReaderPreset>? {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return null
    val presets = mutableListOf<ReaderPreset>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
        val abi = if (obj.has("abiVersion")) obj.optInt("abiVersion", manifestAbi) else manifestAbi
        val settings = obj.optJSONObject("settings") ?: JSONObject()
        presets.add(ReaderPreset(name, abi, settings.toOverrides()))
    }
    return presets
}

private fun JSONObject.toOverrides(): ReaderPresetOverrides = ReaderPresetOverrides(
    displayMode = optStringOrNull("displayMode"),
    deviceManagedRefresh = optBoolOrNull("deviceManagedRefresh"),
    webtoonOverlapPercent = optIntOrNull("webtoonOverlapPercent"),
    novelFontSizeEm = optFloatOrNull("novelFontSizeEm"),
    novelLineHeight = optFloatOrNull("novelLineHeight"),
    novelMarginPreset = optStringOrNull("novelMarginPreset"),
    novelFontFamily = optStringOrNull("novelFontFamily"),
    novelTextAlign = optStringOrNull("novelTextAlign"),
    novelHyphenationLang = optStringOrNull("novelHyphenationLang"),
    novelFontWeight = optIntOrNull("novelFontWeight"),
    guidedPanelOverlay = optBoolOrNull("guidedPanelOverlay"),
)

private fun JSONObject.optStringOrNull(key: String): String? =
    if (has(key) && get(key) is String) getString(key).takeIf { it.isNotBlank() } else null
private fun JSONObject.optBoolOrNull(key: String): Boolean? =
    if (has(key) && get(key) is Boolean) getBoolean(key) else null
private fun JSONObject.optIntOrNull(key: String): Int? =
    if (has(key) && get(key) is Number) getInt(key) else null
private fun JSONObject.optFloatOrNull(key: String): Float? =
    if (has(key) && get(key) is Number) getDouble(key).toFloat() else null
```

- [ ] **Step 5: Run, expect PASS**

Run: `./gradlew :data:test --tests "com.komgareader.data.plugin.ReaderPresetParserTest"`
Expected: PASS (6 tests).

- [ ] **Step 6: Write the failing apply test** (`ApplyReaderPresetTest.kt`, domain)

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.ReaderPresetOverrides
import kotlin.test.Test
import kotlin.test.assertEquals

class ApplyReaderPresetTest {
    @Test fun appliesOnlyNonNullFields() {
        val applied = linkedMapOf<String, Any>()
        val sink = ReaderPresetSink(
            setDisplayMode = { applied["displayMode"] = it },
            setDeviceManagedRefresh = { applied["deviceManagedRefresh"] = it },
            setWebtoonOverlapPercent = { applied["webtoonOverlapPercent"] = it },
            setNovelFontSizeEm = { applied["novelFontSizeEm"] = it },
            setNovelLineHeight = { applied["novelLineHeight"] = it },
            setNovelMarginPreset = { applied["novelMarginPreset"] = it },
            setNovelFontFamily = { applied["novelFontFamily"] = it },
            setNovelTextAlign = { applied["novelTextAlign"] = it },
            setNovelHyphenationLang = { applied["novelHyphenationLang"] = it },
            setNovelFontWeight = { applied["novelFontWeight"] = it },
            setGuidedPanelOverlay = { applied["guidedPanelOverlay"] = it },
        )
        applyReaderPreset(ReaderPresetOverrides(novelFontSizeEm = 1.2f, novelMarginPreset = "WIDE"), sink)
        assertEquals(mapOf("novelFontSizeEm" to 1.2f, "novelMarginPreset" to "WIDE"), applied)
    }
}
```

- [ ] **Step 7: Run, expect FAIL** then **create `ApplyReaderPreset.kt`** (domain)

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.ReaderPresetOverrides

/**
 * Sink for [applyReaderPreset] — decouples the pure apply order from the concrete
 * SettingsRepository wiring (testable without Android). The shell (ViewModel) passes in the real
 * setters.
 */
class ReaderPresetSink(
    val setDisplayMode: (String) -> Unit,
    val setDeviceManagedRefresh: (Boolean) -> Unit,
    val setWebtoonOverlapPercent: (Int) -> Unit,
    val setNovelFontSizeEm: (Float) -> Unit,
    val setNovelLineHeight: (Float) -> Unit,
    val setNovelMarginPreset: (String) -> Unit,
    val setNovelFontFamily: (String) -> Unit,
    val setNovelTextAlign: (String) -> Unit,
    val setNovelHyphenationLang: (String) -> Unit,
    val setNovelFontWeight: (Int) -> Unit,
    val setGuidedPanelOverlay: (Boolean) -> Unit,
)

/** Applies only the set (non-null) fields of a preset via the [sink]. */
fun applyReaderPreset(o: ReaderPresetOverrides, sink: ReaderPresetSink) {
    o.displayMode?.let(sink.setDisplayMode)
    o.deviceManagedRefresh?.let(sink.setDeviceManagedRefresh)
    o.webtoonOverlapPercent?.let(sink.setWebtoonOverlapPercent)
    o.novelFontSizeEm?.let(sink.setNovelFontSizeEm)
    o.novelLineHeight?.let(sink.setNovelLineHeight)
    o.novelMarginPreset?.let(sink.setNovelMarginPreset)
    o.novelFontFamily?.let(sink.setNovelFontFamily)
    o.novelTextAlign?.let(sink.setNovelTextAlign)
    o.novelHyphenationLang?.let(sink.setNovelHyphenationLang)
    o.novelFontWeight?.let(sink.setNovelFontWeight)
    o.guidedPanelOverlay?.let(sink.setGuidedPanelOverlay)
}
```

- [ ] **Step 8: Run both test suites, expect PASS**

Run: `./gradlew :data:test --tests "com.komgareader.data.plugin.ReaderPresetParserTest" :domain:test --tests "com.komgareader.domain.usecase.ApplyReaderPresetTest"`
Expected: PASS.

- [ ] **Step 9: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/ReaderPreset.kt domain/src/main/kotlin/com/komgareader/domain/usecase/ApplyReaderPreset.kt domain/src/test/kotlin/com/komgareader/domain/usecase/ApplyReaderPresetTest.kt data/src/main/kotlin/com/komgareader/data/plugin/ReaderPresetParser.kt data/src/test/kotlin/com/komgareader/data/plugin/ReaderPresetParserTest.kt
git commit -m "feat(reader-preset): ReaderPreset model + parser + pure apply use-case"
```

---

### Task 3: Language-spec parser

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/plugin/LanguageSpecParser.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/plugin/LanguageSpecParserTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.komgareader.data.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LanguageSpecParserTest {
    private val abi = 2

    @Test fun parsesLanguage() {
        val json = """
            {"abiVersion":2,"code":"es","name":"Español",
             "strings":{"appName":"Komga Reader","libraryTitle":"Biblioteca",
                        "downloadingChapters":"Cargando {count} capítulos…"}}
        """.trimIndent()
        val spec = parseLanguageSpec(json, abi)!!
        assertEquals("es", spec.code)
        assertEquals("Español", spec.name)
        assertEquals("Biblioteca", spec.strings["libraryTitle"])
        assertEquals("Cargando {count} capítulos…", spec.strings["downloadingChapters"])
    }

    @Test fun nullWhenCodeMissing() {
        assertNull(parseLanguageSpec("""{"name":"X","strings":{}}""", abi))
    }

    @Test fun nullWhenNameMissing() {
        assertNull(parseLanguageSpec("""{"code":"es","strings":{}}""", abi))
    }

    @Test fun nullWhenStringsMissing() {
        assertNull(parseLanguageSpec("""{"code":"es","name":"Español"}""", abi))
    }

    @Test fun nullWhenNotObject() {
        assertNull(parseLanguageSpec("[]", abi))
    }
}
```

- [ ] **Step 2: Run, expect FAIL**

Run: `./gradlew :data:test --tests "com.komgareader.data.plugin.LanguageSpecParserTest"`

- [ ] **Step 3: Create `LanguageSpecParser.kt`**

```kotlin
package com.komgareader.data.plugin

import org.json.JSONObject

/** A discovered language payload (data-only plugin category LANGUAGE). */
data class LanguageSpec(
    val code: String,
    val name: String,
    val abiVersion: Int,
    val strings: Map<String, String>,
)

/**
 * Parses a single language JSON object into [LanguageSpec]. Pure — no Android/I/O. `null` if the
 * top level is not an object or `code`/`name`/`strings` are missing. Non-string values in the
 * `strings` object are skipped. If `abiVersion` is missing, it inherits [manifestAbi].
 */
fun parseLanguageSpec(json: String, manifestAbi: Int): LanguageSpec? {
    val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val code = obj.optString("code").takeIf { it.isNotBlank() } ?: return null
    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return null
    val stringsObj = obj.optJSONObject("strings") ?: return null
    val abi = if (obj.has("abiVersion")) obj.optInt("abiVersion", manifestAbi) else manifestAbi
    val strings = buildMap {
        stringsObj.keys().forEach { key ->
            if (stringsObj.get(key) is String) put(key, stringsObj.getString(key))
        }
    }
    return LanguageSpec(code, name, abi, strings)
}
```

- [ ] **Step 4: Run, expect PASS**

Run: `./gradlew :data:test --tests "com.komgareader.data.plugin.LanguageSpecParserTest"`

- [ ] **Step 5: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/LanguageSpecParser.kt data/src/test/kotlin/com/komgareader/data/plugin/LanguageSpecParserTest.kt
git commit -m "feat(language): LanguageSpec + parseLanguageSpec (pure)"
```

---

### Task 4: `MapBackedStrings` (runtime override)

`MapBackedStrings` implements the **whole** `Strings` interface. **Generate it mechanically from `Strings.kt`** — the compiler enforces completeness (every missing member = compile error; nothing can drift). Properties: `overrides["<name>"] ?: fallback.<name>`. Functions: interpolate the placeholder template, otherwise fallback.

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/i18n/MapBackedStrings.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/i18n/MapBackedStringsTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.komgareader.app.i18n

import kotlin.test.Test
import kotlin.test.assertEquals

class MapBackedStringsTest {
    @Test fun overrideWins() {
        val s = MapBackedStrings(mapOf("libraryTitle" to "Biblioteca"), StringsEn)
        assertEquals("Biblioteca", s.libraryTitle)
    }

    @Test fun missingKeyFallsBackToEnglish() {
        val s = MapBackedStrings(mapOf("libraryTitle" to "Biblioteca"), StringsEn)
        assertEquals(StringsEn.appName, s.appName)   // not overridden → EN
    }

    @Test fun functionTemplateInterpolates() {
        val s = MapBackedStrings(mapOf("downloadingChapters" to "Cargando {count} capítulos…"), StringsEn)
        assertEquals("Cargando 3 capítulos…", s.downloadingChapters(3))
    }

    @Test fun functionFallsBackWhenAbsent() {
        val s = MapBackedStrings(emptyMap(), StringsEn)
        assertEquals(StringsEn.downloadingChapters(5), s.downloadingChapters(5))
    }
}
```

- [ ] **Step 2: Run, expect FAIL**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.i18n.MapBackedStringsTest"`

- [ ] **Step 3: Generate `MapBackedStrings.kt`**

Read `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt` and produce ONE override for EVERY interface member.

- For every `val <name>: String` →
  ```kotlin
  override val <name>: String get() = overrides["<name>"] ?: fallback.<name>
  ```
- For the parameterized functions (exactly these four; verify against Strings.kt and adjust if more exist):
  ```kotlin
  override fun downloadingChapters(count: Int): String =
      overrides["downloadingChapters"]?.replace("{count}", count.toString()) ?: fallback.downloadingChapters(count)
  override fun downloadFailed(message: String): String =
      overrides["downloadFailed"]?.replace("{message}", message) ?: fallback.downloadFailed(message)
  override fun searchInCollection(name: String): String =
      overrides["searchInCollection"]?.replace("{name}", name) ?: fallback.searchInCollection(name)
  override fun sourceLabel(id: Long): String =
      overrides["sourceLabel"]?.replace("{id}", id.toString()) ?: fallback.sourceLabel(id)
  ```

Class skeleton:
```kotlin
package com.komgareader.app.i18n

/**
 * [Strings] from a runtime override map (language plugin, category LANGUAGE). Every property/function
 * first reads [overrides] (key = interface member name), otherwise falls back to [fallback] (built-in,
 * usually [StringsEn]) — a partial plugin stays usable. Functions interpolate the
 * placeholders (`{count}`/`{message}`/`{name}`/`{id}`) in the override template.
 *
 * GENERATED from Strings.kt: every member override here is mandatory (the interface enforces
 * completeness → no silent drift). New strings in the interface require a new line here (compile error otherwise).
 */
class MapBackedStrings(
    private val overrides: Map<String, String>,
    private val fallback: Strings,
) : Strings {
    // ... 261 val overrides + 4 fun overrides (generated)
}
```

- [ ] **Step 4: Run, expect PASS**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.i18n.MapBackedStringsTest"`
Expected: PASS. If `:app:compileDebugKotlin` complains about a missing/extra override, add/fix exactly that member until it compiles (the compiler is the completeness check).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/MapBackedStrings.kt app/src/test/kotlin/com/komgareader/app/i18n/MapBackedStringsTest.kt
git commit -m "feat(i18n): MapBackedStrings runtime override with English fallback"
```

---

### Task 5: PluginCatalog discovery for LANGUAGE + READER_PRESET

**Files:** Modify `app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt`.

- [ ] **Step 1: Add StateFlows** (next to `_presetPlugins`, ~line 71):

```kotlin
    private val _languagePlugins = MutableStateFlow<List<LanguageSpec>>(emptyList())
    val languagePlugins: StateFlow<List<LanguageSpec>> = _languagePlugins.asStateFlow()

    private val _readerPresetPlugins = MutableStateFlow<List<ReaderPreset>>(emptyList())
    val readerPresetPlugins: StateFlow<List<ReaderPreset>> = _readerPresetPlugins.asStateFlow()
```

Add imports at the top:
```kotlin
import com.komgareader.data.plugin.LanguageSpec
import com.komgareader.data.plugin.parseLanguageSpec
import com.komgareader.data.plugin.parseReaderPresetSpecs
import com.komgareader.domain.model.ReaderPreset
import com.komgareader.plugin.PluginCategory
```

- [ ] **Step 2: Discover them in `scanLocal()`** (in the `scanLocal` block, after the `presets` determination, before `_sources.value = …`):

```kotlin
        val languages = withContext(Dispatchers.IO) {
            runCatching {
                pluginHost.discoverDataPlugins(PluginCategory.LANGUAGE)
                    .mapNotNull { parseLanguageSpec(it.assetJson, it.abiVersion) }
            }.onFailure { Log.w("PluginCatalog", "discoverLanguagePlugins failed", it) }
                .getOrDefault(emptyList())
        }
        val readerPresets = withContext(Dispatchers.IO) {
            runCatching {
                pluginHost.discoverDataPlugins(PluginCategory.READER_PRESET)
                    .flatMap { parseReaderPresetSpecs(it.assetJson, it.abiVersion).orEmpty() }
            }.onFailure { Log.w("PluginCatalog", "discoverReaderPresetPlugins failed", it) }
                .getOrDefault(emptyList())
        }
```
and after `_presetPlugins.value = presets`:
```kotlin
        _languagePlugins.value = languages
        _readerPresetPlugins.value = readerPresets
```

- [ ] **Step 3: Verify compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt
git commit -m "feat(plugin-catalog): discover LANGUAGE + READER_PRESET plugins"
```

---

### Task 6: Feature C — wire up language selection

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/i18n/LanguageResolver.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt` (`LanguageSettingsContent`)
- Test: `app/src/test/kotlin/com/komgareader/app/i18n/LanguageResolverTest.kt`

- [ ] **Step 1: Write the failing resolver test**

```kotlin
package com.komgareader.app.i18n

import com.komgareader.data.plugin.LanguageSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class LanguageResolverTest {
    @Test fun builtinDe() { assertSame(StringsDe, resolveStrings("de", emptyList())) }
    @Test fun builtinEn() { assertSame(StringsEn, resolveStrings("en", emptyList())) }

    @Test fun pluginLanguageBuildsMapBacked() {
        val es = LanguageSpec("es", "Español", 2, mapOf("libraryTitle" to "Biblioteca"))
        val s = resolveStrings("es", listOf(es))
        assertEquals("Biblioteca", s.libraryTitle)
        assertEquals(StringsEn.appName, s.appName)   // fallback EN
    }

    @Test fun unknownCodeFallsBackToEnglish() {
        assertSame(StringsEn, resolveStrings("zz", emptyList()))
    }
}
```

- [ ] **Step 2: Run, expect FAIL**, then **create `LanguageResolver.kt`**

```kotlin
package com.komgareader.app.i18n

import com.komgareader.data.plugin.LanguageSpec

/**
 * Resolves the stored language code to the active [Strings]. Built-in `de`/`en` first; otherwise an
 * installed language plugin with this code → [MapBackedStrings] with EN fallback; otherwise [StringsEn]
 * (safe default, never null). Mirrors the StubSource/default principle of the data-only seams.
 */
fun resolveStrings(code: String, installed: List<LanguageSpec>): Strings = when (code) {
    "de" -> StringsDe
    "en" -> StringsEn
    else -> installed.firstOrNull { it.code == code }
        ?.let { MapBackedStrings(it.strings, StringsEn) }
        ?: StringsEn
}
```

- [ ] **Step 3: Run, expect PASS**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.i18n.LanguageResolverTest"`

- [ ] **Step 4: Expose languages + flow in `SettingsViewModel.kt`**

The constructor already has access to `PluginCatalog` (injected? — if not, add `catalog: PluginCatalog` to the constructor; it is a `@Singleton`). Add:
```kotlin
    val availableLanguages = catalog.languagePlugins
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
```
(Import `com.komgareader.data.plugin.LanguageSpec` if needed for the type annotation.)

- [ ] **Step 5: Build active Strings in `MainActivity.kt`** (change the block at lines 100–121)

Replace `val language = if (languageStr == "en") Language.EN else Language.DE` and the `LocalStrings provides stringsFor(language)` with a resolution via the resolver:
```kotlin
    val installedLanguages by settingsViewModel.availableLanguages.collectAsState()
    val activeStrings = resolveStrings(languageStr, installedLanguages)
```
and in the `CompositionLocalProvider`:
```kotlin
        LocalStrings provides activeStrings,
```
Imports: `com.komgareader.app.i18n.resolveStrings`. `Language`/`stringsFor` stay referenced for `LanguageSettingsContent`; if unused here, remove their import so it builds without warnings.

- [ ] **Step 6: Dynamic language picker in `LanguageSettingsContent`** (`SettingsContent.kt` ~699–713)

Replace the `Language.entries.forEach` loop with built-ins **plus** installed plugins:
```kotlin
@Composable
fun LanguageSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val languageStr by viewModel.language.collectAsState()
    val installed by viewModel.availableLanguages.collectAsState()
    SettingsGroup(s.settingsLanguage, query) {
        Language.entries.forEach { lang ->
            val label = when (lang) {
                Language.DE -> "Deutsch"
                Language.EN -> "English"
            }
            ChoiceRow(label, selected = lang.code == languageStr, query = query, dense = true) {
                viewModel.setLanguage(lang.code)
            }
        }
        installed.forEach { spec ->
            ChoiceRow(spec.name, selected = spec.code == languageStr, query = query, dense = true) {
                viewModel.setLanguage(spec.code)
            }
        }
    }
}
```

- [ ] **Step 7: Verify compile + tests**

Run: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest --tests "com.komgareader.app.i18n.*"`
Expected: BUILD SUCCESSFUL, language tests green.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/LanguageResolver.kt app/src/test/kotlin/com/komgareader/app/i18n/LanguageResolverTest.kt app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt app/src/main/kotlin/com/komgareader/app/MainActivity.kt app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt
git commit -m "feat(language): resolve active Strings via installed language plugins + dynamic picker"
```

---

### Task 7: Feature B — apply reader preset (VM + UI)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt` (`GeneralScope`)

- [ ] **Step 1: Expose presets + apply in `SettingsViewModel.kt`**

```kotlin
    val readerPresets = catalog.readerPresetPlugins
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun applyReaderPreset(preset: ReaderPreset) {
        applyReaderPreset(
            preset.overrides,
            ReaderPresetSink(
                setDisplayMode = ::setDisplayMode,
                setDeviceManagedRefresh = ::setDeviceManagedRefresh,
                setWebtoonOverlapPercent = ::setWebtoonOverlap,
                setNovelFontSizeEm = ::setNovelFontSizeEm,
                setNovelLineHeight = ::setNovelLineHeight,
                setNovelMarginPreset = ::setNovelMarginPreset,
                setNovelFontFamily = ::setNovelFontFamily,
                setNovelTextAlign = ::setNovelTextAlign,
                setNovelHyphenationLang = ::setNovelHyphenationLang,
                setNovelFontWeight = ::setNovelFontWeight,
                setGuidedPanelOverlay = ::setGuidedPanelOverlay,
            ),
        )
    }
```
Imports: `com.komgareader.domain.model.ReaderPreset`, `com.komgareader.domain.usecase.ReaderPresetSink`, `com.komgareader.domain.usecase.applyReaderPreset`. **Note:** if `setDisplayMode` is still missing in the VM (exploration showed `setDeviceManagedRefresh` etc., but check `setDisplayMode`), add the missing wrappers analogous to the existing setters (`fun setDisplayMode(value: String) = viewModelScope.launch { settings.setDisplayMode(value) }.let {}`).

- [ ] **Step 2: Add an "apply preset" row to `GeneralScope`** (`SettingsContent.kt`, in `GeneralScope`, before its closing `}` at ~line 521)

```kotlin
        val presets by viewModel.readerPresets.collectAsState()
        var confirmPreset by remember { mutableStateOf<ReaderPreset?>(null) }
        if (presets.isEmpty()) {
            InfoRow(s.readerPresetApply, s.readerPresetNone, query = query)
        } else {
            PickerRow(
                label = s.readerPresetApply,
                value = "",
                query = query,
                options = presets.map { PickerOption(it.name, it.name) },
                onSelect = { name -> confirmPreset = presets.firstOrNull { it.name == name } },
            )
        }
        confirmPreset?.let { p ->
            EinkModal(
                title = s.readerPresetConfirmTitle,
                onDismiss = { confirmPreset = null },
                confirmLabel = s.readerPresetApply,
                onConfirm = { viewModel.applyReaderPreset(p); confirmPreset = null },
                dismissLabel = s.cancel,
            ) { Text(s.readerPresetConfirmBody(p.name), style = MaterialTheme.typography.bodyMedium) }
        }
```
Imports: `com.komgareader.domain.model.ReaderPreset`. **Important:** check the real names of the existing settings composables (`PickerRow`/`PickerOption`/`InfoRow`/`EinkModal`) in the file and use exactly the existing helper signatures; adapt the calls above to the actual parameters (e.g. the picker row may be named differently). If no fitting "select-only" helper exists, use `ChoiceRow` per preset analogous to the language picker instead of `PickerRow`.

- [ ] **Step 3: Verify compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt
git commit -m "feat(reader-preset): apply discovered presets from reader settings (confirm dialog)"
```

---

### Task 8: Feature A — shared plugin-add flow + "plugin" segment

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/plugins/AddPluginSourceFlow.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt` (`AddConnectionModal`)
- Modify if needed: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt` (reuse the flow instead of a duplicate)

- [ ] **Step 1: Extract the shared add-flow** — `AddPluginSourceFlow.kt`

A composable that encapsulates the TOFU→config→persist flow for a list of discovered source plugins, so the plugins tab AND AddConnectionModal both use it. It renders the `PluginTofuModal`+`PluginConfigModal` (existing in `PluginSourceFlow.kt`) and calls `onAdd(plugin, values)` on completion:
```kotlin
package com.komgareader.app.ui.plugins

import androidx.compose.runtime.*
import com.komgareader.plugin.host.DiscoveredPlugin

/**
 * Shared TOFU→config→persist flow for adding a source-plugin connection. Holds the
 * 2-stage modal state and calls [onAdd] with the chosen plugin + config values. Reused by the
 * plugins tab and "add server" (shared-structure-before-variants). [trigger] = currently chosen
 * plugin (set from outside); null = nothing open.
 */
@Composable
fun AddPluginSourceModals(
    trigger: DiscoveredPlugin?,
    onDismiss: () -> Unit,
    onAdd: (DiscoveredPlugin, Map<String, String>) -> Unit,
) {
    var confirmed by remember(trigger) { mutableStateOf(false) }
    val plugin = trigger ?: return
    if (!confirmed) {
        PluginTofuModal(plugin = plugin, onDismiss = onDismiss, onConfirm = { confirmed = true })
    } else {
        PluginConfigModal(
            plugin = plugin,
            onDismiss = onDismiss,
            onSubmit = { values -> onAdd(plugin, values); onDismiss() },
        )
    }
}
```
If `PluginsScreen` today has the same TOFU→config flow inline (`tofuFor` state), **replace** it with `AddPluginSourceModals` (remove the duplicate). Behavior must stay the same.

- [ ] **Step 2: Wire the "Plugin" segment into `AddConnectionModal`** (`SettingsContent.kt`)

The `AddConnectionModal` needs access to the discovered source plugins + the add callback. Pass them in from the settings VM/PluginCatalog (the settings connection UI already uses a VM — add `sourcePlugins: List<DiscoveredPlugin>` and `onAddPluginSource: (DiscoveredPlugin, Map<String,String>) -> Unit` as parameters, fed from `catalog.sources` or the shared `addPluginSource` logic). Extend the selector:
```kotlin
        SegmentedChoiceRow(
            label = s.serverSectionKind,
            options = listOf(
                SegmentOption(SourceKind.KOMGA.name, "Komga"),
                SegmentOption(SourceKind.OPDS.name, "OPDS"),
                SegmentOption(SourceKind.PLUGIN.name, s.serverKindPlugin),
            ),
            selectedKey = kindInput.name,
            onSelect = { kindInput = SourceKind.valueOf(it) },
        )
```
If `kindInput == SourceKind.PLUGIN`: instead of the URL fields, render a selection of the `sourcePlugins` (per plugin a `ChoiceRow` that sets `pluginTrigger = plugin`); empty → `Text(s.addServerNoSourcePlugins)`. At the bottom of the modal, hook in `AddPluginSourceModals(trigger = pluginTrigger, onDismiss = { pluginTrigger = null }, onAdd = onAddPluginSource)`. The regular `onSave` confirm button stays active only for KOMGA/OPDS (`confirmEnabled` accordingly: for PLUGIN false, since the add goes through the plugin flow).

**Seam A:** no concrete source type moves into the VM — `DiscoveredPlugin`/`addPluginSource` are the generic plugin boundary (like in the plugins tab), no `KomgaSource` etc.

- [ ] **Step 3: Verify compile + existing plugin tests**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/AddPluginSourceFlow.kt app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt
git commit -m "feat(settings): add source plugins via the add-server selector (shared add-flow)"
```

---

### Task 9: Plugins-tab hub shows Language + Reader-Preset

**Files:** Modify `app/.../ui/plugins/PluginsViewModel.kt`, `PluginsScreen.kt` (+ possibly `PluginCatalog`/`PluginKind`).

- [ ] **Step 1: Inspect current `PluginKind` + installed-list assembly**

Run: `grep -rn "enum class PluginKind\\|PluginKind\." app/src/main/kotlin/com/komgareader/app/ | head -40`
Understand how `installed` items (`PluginKind.SOURCE`/`PRESET`) are built and how uninstall/type filter work.

- [ ] **Step 2: Extend `PluginKind` + installed assembly** to include `LANGUAGE` and `READER_PRESET`

Add the two enum values and build an installed row for each discovered `languagePlugins`/`readerPresetPlugins` (title = `spec.name` / `preset.name`, `typeLabel` = new i18n labels, uninstall = `uninstall(packageName)`). **Note:** language/reader-preset specs currently carry no `packageName` (the parser only returns content). For the uninstall row, pass the `packageName` from discovery through: extend the `PluginCatalog` flows to a pair `(packageName, spec)` OR additionally keep the `DiscoveredDataPlugin` list per category. Pick the smaller diff: in `PluginCatalog`, instead of `List<LanguageSpec>`, carry a `List<InstalledData<LanguageSpec>>` with `packageName` + `displayName` + `spec` (analogous for ReaderPreset). Adjust the Task-6/7 consumers (which only need `spec.name`/`spec.strings`/`overrides`) accordingly (`.map { it.spec }` at the consumption site).

New i18n labels in Strings (interface+DE+EN): `pluginTabLanguageLabel` ("language"/"Language"), `pluginTabReaderPresetLabel` ("Reader-Preset"). **Afterwards extend `MapBackedStrings` with these members** (compile error points at it).

- [ ] **Step 3: Render the new kinds in `PluginsScreen`** analogous to the existing `PluginKind.SOURCE`/`PRESET` branches (display + uninstall only; no configure for data-only — or configure shows an info). Extend the type-filter chip with the two categories.

- [ ] **Step 4: Verify compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt app/src/main/kotlin/com/komgareader/app/i18n/MapBackedStrings.kt
git commit -m "feat(plugins): hub lists installed language + reader-preset plugins"
```

---

### Task 10: Deliverable plugin repos under `/plugins/`

Four data-only plugins from `_template-data/`: es/fr/it (LANGUAGE) + 1 reader-preset sample. Each its own directory under `plugins/` (gitignored in the main repo — **not** committed, only built/installed locally). This task creates the source trees; they are the real APK repos.

- [ ] **Step 1: Build the reader-preset sample** `plugins/komga-reader-preset-eink/`

Copy from `plugins/_template-data/`. Manifest `DATA_CATEGORY=READER_PRESET`, `DATA_ASSET=data.json`, `ABI_VERSION=2`, own `applicationId` (e.g. `com.komgareader.preset.reader.eink`), label "E-Ink Reader Presets". `assets/data.json`:
```json
[
  {"abiVersion":2,"name":"E-Ink comfortable novel",
   "settings":{"novelFontSizeEm":1.2,"novelLineHeight":1.4,"novelMarginPreset":"WIDE","novelTextAlign":"LEFT","deviceManagedRefresh":true}},
  {"abiVersion":2,"name":"Dense webtoon",
   "settings":{"webtoonOverlapPercent":10}}
]
```

- [ ] **Step 2: Generate the three language payloads**

For each language (es/fr/it) one directory `plugins/komga-lang-<code>/` from `_template-data/`. Manifest `DATA_CATEGORY=LANGUAGE`, `DATA_ASSET=data.json`, `ABI_VERSION=2`, `applicationId` `com.komgareader.lang.<code>`, label = endonym (Español/Français/Italiano). `assets/data.json` = `{"abiVersion":2,"code":"<code>","name":"<endonym>","strings":{ … }}`.

**How to produce the `strings` content:** read ALL `override val …` strings from `StringsEn` in `app/.../i18n/Strings.kt` and translate every **value** into the target language idiom. The keys are the property names (e.g. `"libraryTitle"`). **Keep placeholders:** where EN uses `$count`/`$message`/`$name`/`$id` (the 4 functions), write the template with `{count}`/`{message}`/`{name}`/`{id}` (e.g. `"downloadingChapters":"Cargando {count} capítulos…"`). Complete (all keys); machine translation is ok (raw), real accents/umlauts.

> These three translation payloads are large — they are produced via three **parallel** translation subagents (one per language), each reading `StringsEn` and writing the JSON. See execution notes below.

- [ ] **Step 3: Update `plugins/README.md`** to name the four concrete repos in a table (name, category, applicationId).

- [ ] **Step 4: Confirm they are gitignored** (only content local, not committed except the README update)

Run: `git status --short plugins`
Expected: only `plugins/README.md` (changed) appears; the four new plugin directories are ignored via `/plugins/*/`.

- [ ] **Step 5: Commit (README only)**

```bash
git add plugins/README.md
git commit -m "docs(plugins): list es/fr/it language + e-ink reader-preset deliverable repos"
```

---

### Task 11: E2E + docs-match-code

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/PluginLanguageTest.kt`
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/PluginReaderPresetTest.kt`
- Modify: `.claude/rules/architecture-seams.md`

- [ ] **Step 1: Language E2E** (pattern like `PluginColorPresetTest`, `assumeTrue`-gated)

```kotlin
package com.komgareader.app.ci

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.data.plugin.parseLanguageSpec
import com.komgareader.plugin.PluginCategory
import com.komgareader.plugin.host.PluginHost
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PluginLanguageTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val host = PluginHost(ctx)
    private val pkg = "com.komgareader.lang.es"
    private fun installed(p: String) = runCatching { ctx.packageManager.getPackageInfo(p, 0); true }.getOrDefault(false)

    @Test fun language_plugin_discovered_and_parsed() {
        assumeTrue("Language APK '$pkg' not installed — skipped", installed(pkg))
        val data = host.discoverDataPlugins(PluginCategory.LANGUAGE)
        assertTrue("No LANGUAGE plugin discovered", data.isNotEmpty())
        val spec = parseLanguageSpec(data.first().assetJson, data.first().abiVersion)
        assertTrue("Spec must carry code+strings", spec != null && spec.code.isNotBlank() && spec.strings.isNotEmpty())
    }
}
```

- [ ] **Step 2: Reader-preset E2E** (analogous, `pkg = \"com.komgareader.preset.reader.eink\"`, `PluginCategory.READER_PRESET`, `parseReaderPresetSpecs`, assert non-empty preset list with non-blank `name`).

- [ ] **Step 3: Compile the androidTest** (device run deferred like color-preset; the known pre-existing Hilt-androidTest assemble bug is independent)

Run: `./gradlew :app:compileDebugAndroidTestKotlin` (if this task exists) or `:app:assembleDebugAndroidTest` — if the latter fails on the known pre-existing Hilt `RepoStore`/`PluginRepoClient` MissingBinding, that is **not** from this work; note it in the task review. Compiling the new test classes must not fail on our types.

- [ ] **Step 4: docs-match-code** — add to `.claude/rules/architecture-seams.md` (plugin-loader actual) a sentence:

```markdown
- **Reader-preset + language plugins (actual, 2026-06-12, Spec 2):** Two new data-only categories via
  `discoverDataPlugins`: `READER_PRESET` (named partial snapshots of the reader settings → `parseReaderPresetSpecs`
  → `applyReaderPreset` mutates only set fields, **no** Room table) and `LANGUAGE` (runtime i18n override
  `MapBackedStrings` with EN fallback, the `language` setting holds any code, `resolveStrings` in MainActivity).
  Source plugins are now also addable via the "add server" selector ("Plugin" segment, shared
  `AddPluginSourceModals` flow), not only in the plugins tab. Deliverables: `/plugins/komga-lang-{es,fr,it}`,
  `/plugins/komga-reader-preset-eink`.
```

- [ ] **Step 5: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/PluginLanguageTest.kt app/src/androidTest/kotlin/com/komgareader/app/ci/PluginReaderPresetTest.kt .claude/rules/architecture-seams.md
git commit -m "test(plugins): language + reader-preset E2E (assumeTrue) + docs-match-code"
```

---

## Execution notes

- **Task 10 Step 2 (translations):** three parallel translation subagents (es/fr/it), each reads `StringsEn` from `Strings.kt` and writes `plugins/komga-lang-<code>/src/main/assets/data.json` with all keys translated, placeholders `{…}` kept, real accents.
- **`MapBackedStrings` (Task 4) + new strings (Task 1, 9):** order matters — new interface strings BEFORE the `MapBackedStrings` generation; later string adds (Task 9) pull in a `MapBackedStrings` line (the compiler enforces it). Whoever does Task 9 builds `MapBackedStrings` along.
- **UI helper names (Task 7, 8):** the plan names plausible composable names (`PickerRow`, `EinkModal`, `ChoiceRow`); the implementer checks the real signatures in the file and adapts the calls instead of inventing them.

## Self-review result

- **Spec coverage:** Feature A → Task 8 (+ strings Task 1); Feature B → Task 2,7 (+ deliverable Task 10); Feature C → Task 3,4,6 (+ deliverables Task 10); cross-cutting PluginCatalog → Task 5; hub → Task 9; tests/docs → Task 11. All covered.
- **Placeholder scan:** code for the pure/tricky parts (parser, MapBackedStrings pattern, resolver, apply) is complete; bulk-mechanical parts (261 overrides, 3 translations) have a clear source (`Strings.kt`) + compiler safety net instead of invented inline content — deliberate, since 261×4 values are not sensibly inline-able.
- **Type consistency:** `parseReaderPresetSpecs(json, abi): List<ReaderPreset>?`, `ReaderPresetOverrides` (nullable fields), `applyReaderPreset(overrides, sink)` + `ReaderPresetSink` consistent Task 2↔7. `parseLanguageSpec(json, abi): LanguageSpec?`, `LanguageSpec(code,name,abiVersion,strings)`, `resolveStrings(code, installed): Strings`, `MapBackedStrings(overrides, fallback)` consistent Task 3↔4↔6. `discoverDataPlugins(category)` from the foundation used consistently (Task 5).
