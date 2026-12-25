# Plugin tab + color-preset plugin (type c, data-only) + import UI removed — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Color-filter presets become **data-only plugin APKs** (JSON asset, no code/TOFU/multidex); the existing **Plugins tab** manages all installed plugin APKs (sources + presets) with ⚙ Configure and 🗑 Uninstall; the bespoke color-filter import UI is removed; an example preset plugin proves the chain.

**Architecture:** The host reads the JSON asset of a third-party APK via `createPackageContext(pkg, 0).assets` (flags 0 = resources only, **no** classloader) — this fully eliminates multidex/signature/TOFU of the code plugins; the ABI gate still applies. The plugin source add flow (TOFU + config form, subsystem 1) moves from Settings into the Plugins tab (shared composables, not duplicated). `color_profiles` gets a nullable column `pluginPackage` (non-destructive migration). Uninstall delivers no reliable callback → cleanup via re-scan on tab `onResume` (purely unit-tested prune planner).

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Room, `org.json` (Preset-Parsing), JUnit5 + MockK (Unit), AndroidJUnit4 (Migrations-/E2E-Instrumented).

**Invariants (mandatory, check before every commit):**
- **Seam A:** Concrete plugin/source types (`DiscoveredPlugin`, `PluginHost`, `SourceRegistration`) live only in `app` wiring + `plugin-host` — never in `domain`. `ColorProfile` stays source/device-neutral (numbers only + nullable `pluginPackage` tag).
- **E-ink design language:** flat, 1.5px border (`EinkTokens.hairline`/`strongBorder`), Lucide via `AppIcons`, **no animation**, `EinkModal`/`EinkInfoDialog`. Visible text **always** via `LocalStrings` (DE+EN parity, real umlaut characters).
- **Seeding gotcha (`komga-eink-color-filter`):** `seedColorProfiles` stays untouched — the new migration only adds the column, no new built-ins. Bump `@Database(version=…)` **and** register the migration.

---

## File Structure

**`plugin-host`** (Asset-Discovery, data-only):
- Modify `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt` — `COLOR_PRESETS`-Key.
- Create `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredPresetPlugin.kt` — Datenklasse.
- Create `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PresetSpecParser.kt` — pure `parsePresetSpecs(json, abi)`.
- Modify `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt` — `discoverColorPresetPlugins()`.
- Modify `plugin-host/build.gradle.kts` — `testImplementation("org.json:json:20231013")` (real org.json instead of Android stub in the unit test).
- Create `plugin-host/src/test/kotlin/com/komgareader/plugin/host/PresetSpecParserTest.kt`.

**`domain`** (neutral tag + repo contract):
- Modify `domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt` — `pluginPackage: String? = null`.
- Modify `domain/src/main/kotlin/com/komgareader/domain/repository/ColorProfileRepository.kt` — `deleteByPluginPackage(pkg)`.

**`data`** (persistence + Migration):
- Modify `data/src/main/kotlin/com/komgareader/data/db/Entities.kt` — `ColorProfileEntity.pluginPackage: String? = null`.
- Modify `data/src/main/kotlin/com/komgareader/data/db/ColorProfileDao.kt` — `deleteByPluginPackage`.
- Modify `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt` — `version=16` + `MIGRATION_15_16`.
- Modify `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt` — register the migration.
- Modify `data/src/main/kotlin/com/komgareader/data/repository/RoomColorProfileRepository.kt` — Mapping + `deleteByPluginPackage`.
- Create `data/src/androidTest/kotlin/com/komgareader/data/db/Migration15To16Test.kt`.

**`app`** (tab, flow shift, import UI out):
- Create `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginPrune.kt` — purer Prune-Planer.
- Create `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt`.
- Modify `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt` — actual UI.
- Create `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginSourceFlow.kt` — `PluginTofuModal`/`PluginConfigModal`/`PluginInfoRow` (aus `SettingsContent` extracted).
- Modify `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt` — remove plugin picker/modals, no longer calls the shared flow.
- Modify `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt` — plugin members out.
- Modify `app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterViewModel.kt` — import logic out.
- Modify `app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterSettingsContent.kt` — import UI out.
- Modify `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt` — new keys, remove import keys.
- Create `app/src/test/kotlin/com/komgareader/app/ui/plugins/PluginPruneTest.kt`.

**`plugin/komga-eink-preset-kindle/`** (example, own git repo, gitignored): minimal APK, pure data.

---

## Task 1: plugin-host — `COLOR_PRESETS`-Key + reiner `parsePresetSpecs`

**Files:**
- Modify: `plugin-host/build.gradle.kts`
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt`
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PresetSpecParser.kt`
- Test: `plugin-host/src/test/kotlin/com/komgareader/plugin/host/PresetSpecParserTest.kt`

- [ ] **Step 1: Put the real org.json on the unit-test classpath**

Android unit tests stub `org.json` (every method throws "not mocked"). To make `parsePresetSpecs` testable purely on the JVM, add the real artifact as `testImplementation`. Extend the `dependencies` block in `plugin-host/build.gradle.kts`:

```kotlin
dependencies {
    api(project(":plugin-api"))
    implementation(project(":source-api"))
    implementation(project(":domain"))
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation("org.json:json:20231013")
}
```

- [ ] **Step 2: Add the `COLOR_PRESETS` manifest key**

`PluginManifestKeys.kt` — the key under which a preset plugin declares the asset file name:

```kotlin
package com.komgareader.plugin.host

/** Manifest metadata keys that a plugin APK declares. */
object PluginManifestKeys {
    const val ENTRY_CLASS = "com.komgareader.plugin.SOURCE"
    const val ABI_VERSION = "com.komgareader.plugin.ABI_VERSION"

    /**
     * Data-only color-preset plugin (type c): value = asset file name (relative to `assets/`)
     * of a JSON list of ColorPresetSpec. Presence of this key → preset plugin, not
     * a source plugin (that one is named by [ENTRY_CLASS]). The host reads the asset WITHOUT plugin code.
     */
    const val COLOR_PRESETS = "com.komgareader.plugin.COLOR_PRESETS"
}
```

- [ ] **Step 3: write a failing test**

`PresetSpecParserTest.kt`:

```kotlin
package com.komgareader.plugin.host

import com.komgareader.plugin.ColorPresetSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PresetSpecParserTest {

    private val abi = 1

    @Test
    fun parsesArrayOfSpecs() {
        val json = """
            [
              {"abiVersion":1,"name":"Kindle Sepia","saturation":0.9,"contrast":1.1,"brightness":0.05},
              {"abiVersion":1,"name":"Kindle Mono","saturation":0.5,"contrast":1.2,"brightness":0.0}
            ]
        """.trimIndent()
        val specs = parsePresetSpecs(json, abi)
        assertEquals(
            listOf(
                ColorPresetSpec(1, "Kindle Sepia", 0.9f, 1.1f, 0.05f),
                ColorPresetSpec(1, "Kindle Mono", 0.5f, 1.2f, 0.0f),
            ),
            specs,
        )
    }

    @Test
    fun usesDiscoveredAbiWhenEntryOmitsIt() {
        // An entry without its own abiVersion field inherits the ABI declared in the manifest.
        val specs = parsePresetSpecs("""[{"name":"X","saturation":1.0,"contrast":1.0,"brightness":0.0}]""", abi)
        assertEquals(1, specs!!.single().abiVersion)
    }

    @Test
    fun emptyArrayParsesToEmptyList() {
        assertEquals(emptyList(), parsePresetSpecs("[]", abi))
    }

    @Test
    fun malformedJsonReturnsNull() {
        assertNull(parsePresetSpecs("not json", abi))
        assertNull(parsePresetSpecs("""{"name":"obj-not-array"}""", abi))
    }

    @Test
    fun entryMissingRequiredFieldIsSkipped() {
        // A broken entry (missing name) is skipped, valid ones remain.
        val json = """[{"saturation":1.0,"contrast":1.0,"brightness":0.0},{"name":"Ok","saturation":1.0,"contrast":1.0,"brightness":0.0}]"""
        val specs = parsePresetSpecs(json, abi)
        assertTrue(specs!!.single().name == "Ok")
    }
}
```

- [ ] **Step 4: Run test to verify it fails**

Run: `./gradlew :plugin-host:testDebugUnitTest --tests "com.komgareader.plugin.host.PresetSpecParserTest"`
Expected: FAIL — `parsePresetSpecs` is not defined (unresolved reference).

- [ ] **Step 5: `parsePresetSpecs` implement**

`PresetSpecParser.kt`:

```kotlin
package com.komgareader.plugin.host

import com.komgareader.plugin.ColorPresetSpec
import org.json.JSONArray

/**
 * Parses a JSON array of color-preset entries (data-only plugin type c) into [ColorPresetSpec].
 * Pure — no Android, no I/O, no classloader; the JSON comes from the host as an already-read
 * String. Returns null if the top level is not an array or the JSON is broken.
 * Individual broken entries (missing required field) are skipped, valid ones remain.
 *
 * If an entry lacks the `abiVersion` field, it inherits [manifestAbi] as declared in the manifest.
 * Value validation (clamp, ABI range, finiteness) is NOT done by this parser, but by
 * `ColorPresetImporter.toProfileOrNull` on import.
 */
fun parsePresetSpecs(json: String, manifestAbi: Int): List<ColorPresetSpec>? {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return null
    val specs = mutableListOf<ColorPresetSpec>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val spec = runCatching {
            ColorPresetSpec(
                abiVersion = if (obj.has("abiVersion")) obj.getInt("abiVersion") else manifestAbi,
                name = obj.getString("name"),
                saturation = obj.getDouble("saturation").toFloat(),
                contrast = obj.getDouble("contrast").toFloat(),
                brightness = obj.getDouble("brightness").toFloat(),
            )
        }.getOrNull() ?: continue
        specs.add(spec)
    }
    return specs
}
```

- [ ] **Step 6: Run test to verify it passes**

Run: `./gradlew :plugin-host:testDebugUnitTest --tests "com.komgareader.plugin.host.PresetSpecParserTest"`
Expected: PASS (5 tests green).

- [ ] **Step 7: Commit**

```bash
git add plugin-host/build.gradle.kts plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt plugin-host/src/main/kotlin/com/komgareader/plugin/host/PresetSpecParser.kt plugin-host/src/test/kotlin/com/komgareader/plugin/host/PresetSpecParserTest.kt
git commit -m "feat(plugin-host): COLOR_PRESETS key + pure parsePresetSpecs (data-only preset plugins)"
```

---

## Task 2: plugin-host — `DiscoveredPresetPlugin` + `discoverColorPresetPlugins()`

Asset read from the third-party APK without code (flags 0). Not unit-testable (needs a real PackageManager) → implementation + green build; verified via the E2E in Task 11.

**Files:**
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredPresetPlugin.kt`
- Modify: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt`

- [ ] **Step 1: `DiscoveredPresetPlugin` create**

`DiscoveredPresetPlugin.kt`:

```kotlin
package com.komgareader.plugin.host

import com.komgareader.plugin.ColorPresetSpec

/**
 * An installed, ABI-compatible **data-only** color-preset plugin (type c). Carries the already
 * parsed from the asset — NO plugin code is loaded (no classloader, no TOFU).
 */
data class DiscoveredPresetPlugin(
    val packageName: String,
    val displayName: String,
    val abiVersion: Int,
    val presets: List<ColorPresetSpec>,
)
```

- [ ] **Step 2: Add `discoverColorPresetPlugins()` in `PluginHost`**

In `PluginHost.kt` after `discoverPlugins()` (before `sourceFor`), insert. Uses `readAbiVersion` (private, already present) and `AbiGate`. `displayName` from the package's app label (preset plugins have no `PluginMetadata`):

```kotlin
    /**
     * All installed, ABI-compatible **data-only** color-preset plugins (type c). Reads per package
     * the asset declared in the manifest under [PluginManifestKeys.COLOR_PRESETS] via
     * `createPackageContext(pkg, 0)` — **flags 0 = resources only, NO code**: no PathClassLoader,
     * no signature check, no multidex issue. Only a single file is read and
     * parsed, plugin code is never executed. Package visibility via app manifest `QUERY_ALL_PACKAGES`.
     */
    fun discoverColorPresetPlugins(): List<DiscoveredPresetPlugin> {
        val pm = context.packageManager
        return pm.getInstalledPackages(PackageManager.GET_META_DATA).mapNotNull { pkg ->
            val meta = pkg.applicationInfo?.metaData ?: return@mapNotNull null
            val assetName = meta.getString(PluginManifestKeys.COLOR_PRESETS) ?: return@mapNotNull null
            val abi = readAbiVersion(meta) ?: return@mapNotNull null
            if (!AbiGate.isCompatible(abi)) return@mapNotNull null
            val json = runCatching {
                context.createPackageContext(pkg.packageName, 0)
                    .assets.open(assetName).bufferedReader().use { it.readText() }
            }.getOrNull() ?: return@mapNotNull null
            val specs = parsePresetSpecs(json, abi) ?: return@mapNotNull null
            val label = runCatching {
                pm.getApplicationLabel(pkg.applicationInfo!!).toString()
            }.getOrNull()?.ifBlank { null } ?: pkg.packageName
            DiscoveredPresetPlugin(pkg.packageName, label, abi, specs)
        }
    }
```

- [ ] **Step 3: Verify build**

Run: `./gradlew :plugin-host:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (no unresolved references; `PackageManager`/`createPackageContext` are already imported or available via `context`).

- [ ] **Step 4: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredPresetPlugin.kt plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt
git commit -m "feat(plugin-host): discoverColorPresetPlugins reads JSON asset without loading code"
```

---

## Task 3: domain — `ColorProfile.pluginPackage` + Repo-contract

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt`
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/ColorProfileRepository.kt`

- [ ] **Step 1: Add the field to the model**

In `ColorProfile.kt` — new nullable field **after** `builtIn` (default `null` keeps all existing constructor calls valid). Add the KDoc line and the data-class field:

KDoc (in the `@param` block after `@param builtIn`):
```kotlin
 * @param pluginPackage Package name of the preset plugin that delivered this profile (null = built-in
 *   or created by the user). Tagged profiles are treated as locked and on uninstall of the
 *   Plugins removed automatically. Source/device-neutral: only a package tag, no source knowledge.
```

Field:
```kotlin
    val builtIn: Boolean,
    val pluginPackage: String? = null,
) {
```

`ColorProfile.OFF` remains unchanged (no `pluginPackage` → null).

- [ ] **Step 2: Add the repository method**

In `ColorProfileRepository.kt` before `setActive`:

```kotlin
    /**
     * Deletes ALL profiles that originate from [pkg] (an uninstalled preset plugin).
     * Built-ins/custom profiles (pluginPackage = null) remain untouched. If the active pointer
     * afterwards points nowhere, [observeActive] automatically falls back to [ColorProfile.OFF].
     */
    suspend fun deleteByPluginPackage(pkg: String)
```

- [ ] **Step 3: Verify build**

Run: `./gradlew :domain:compileKotlin`
Expected: BUILD SUCCESSFUL.

> Note: `:data` (`RoomColorProfileRepository`) implements the interface and no longer compiles now (missing `deleteByPluginPackage` + missing mapping). This is fixed in Task 4 — `:domain` alone builds green.

- [ ] **Step 4: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt domain/src/main/kotlin/com/komgareader/domain/repository/ColorProfileRepository.kt
git commit -m "feat(domain): ColorProfile.pluginPackage tag + deleteByPluginPackage contract"
```

---

## Task 4: data — Entity + Dao + Migration 15→16 + Repo-Mapping

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/Entities.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/db/ColorProfileDao.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomColorProfileRepository.kt`
- Test: `data/src/androidTest/kotlin/com/komgareader/data/db/Migration15To16Test.kt`

- [ ] **Step 1: Add the entity column**

In `Entities.kt`, `ColorProfileEntity` — new **nullable** column **without** `@ColumnInfo(defaultValue=…)` (matches exactly the `ALTER ADD COLUMN … TEXT` without default in Step 3):

```kotlin
    val ditherLevels: Int = 16,
    val builtIn: Boolean,
    val pluginPackage: String? = null,
)
```

- [ ] **Step 2: Add the DAO query**

In `ColorProfileDao.kt` after `deleteCustom`:

```kotlin
    @Query("DELETE FROM color_profiles WHERE pluginPackage = :pkg")
    suspend fun deleteByPluginPackage(pkg: String)
```

- [ ] **Step 3: Migration + Version-Bump**

In `AppDatabase.kt` change `version = 15` → `version = 16` and add the new migration after `MIGRATION_14_15`:

```kotlin
/**
 * v15 → v16: column `pluginPackage` on `color_profiles` (preset-plugin origin, type c).
 * **Additive & non-destructive** — nullable `ALTER ADD COLUMN` without default, exactly matching
 * `ColorProfileEntity.pluginPackage: String? = null` (no `@ColumnInfo(defaultValue=…)`), so that
 * Room's schema validation passes cleanly and `fallbackToDestructiveMigration` does NOT kick in.
 * Existing profiles (built-ins/custom) keep NULL. `seedColorProfiles` stays untouched.
 */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `pluginPackage` TEXT")
    }
}
```

- [ ] **Step 4: Register migration in DI**

In `DataModule.kt`: import `import com.komgareader.data.db.MIGRATION_15_16` (after `MIGRATION_14_15`) and append `MIGRATION_15_16` to the end of the `addMigrations(...)` call list:

```kotlin
                MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15,
                MIGRATION_15_16,
            )
```

- [ ] **Step 5: repo mapping + method**

In `RoomColorProfileRepository.kt`: implement `deleteByPluginPackage` and extend both mappers with `pluginPackage`.

Method (after `delete`):
```kotlin
    override suspend fun deleteByPluginPackage(pkg: String) = dao.deleteByPluginPackage(pkg)
```

`toDomain()` — add last line:
```kotlin
    ditherLevels = ditherLevels, builtIn = builtIn, pluginPackage = pluginPackage,
)
```

`toEntity()` — add last line:
```kotlin
    ditherMode = ditherMode.name, ditherLevels = ditherLevels, builtIn = builtIn, pluginPackage = pluginPackage,
)
```

- [ ] **Step 6: write an instrumented migration test**

`Migration15To16Test.kt` (pattern from `Migration14To15Test`: create raw v15 DB, open with Room+migration to 16, check existing data + new column NULL). The full v15 schema is needed because Room validates ALL tables when opening.

```kotlin
package com.komgareader.data.db

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves that MIGRATION_15_16 is non-destructive: a v15 DB with an existing profile in
 * `color_profiles` is opened at v16 via the real migration. Afterwards (a) the old profile must
 * still be present (no wipe) and (b) the new column `pluginPackage` must exist with NULL.
 */
@RunWith(AndroidJUnit4::class)
class Migration15To16Test {

    private val dbName = "migration-15-16-test-${System.nanoTime()}.db"
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun deleteOldDb() { ctx.deleteDatabase(dbName) }
    @After fun cleanup() { ctx.deleteDatabase(dbName) }

    @Test
    fun migrate15To16_behaeltProfil_undFuegtPluginPackageSpalteHinzu() {
        createV15DatabaseWithColorProfile()

        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_15_16)
            .allowMainThreadQueries()
            .build()

        val cursor = db.openHelper.readableDatabase.query(
            "SELECT `name`, `pluginPackage` FROM `color_profiles` WHERE `id` = 99",
        )
        assertTrue("profiles must still be present after the migration", cursor.moveToFirst())
        assertEquals("Bestand", cursor.getString(0))
         assertTrue("pluginPackage must be NULL for existing data", cursor.isNull(1))
        cursor.close()
        db.close()
    }

    /**
     * Creates a complete v15 database (all tables exactly in the v15 schema) plus an
     * existing profile. Room validates ALL tables when opening — a partial DB would fail.
     */
    private fun createV15DatabaseWithColorProfile() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `server` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `username` TEXT, `apiKeyCiphertext` TEXT, `apiKeyIv` TEXT, `passwordCiphertext` TEXT, `passwordIv` TEXT, `kind` TEXT NOT NULL DEFAULT 'KOMGA', `extrasCiphertext` TEXT, `extrasIv` TEXT)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `downloads` (`bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, `seriesRemoteId` TEXT NOT NULL, `title` TEXT NOT NULL, `format` TEXT NOT NULL, `localPath` TEXT NOT NULL, `totalPages` INTEGER NOT NULL, `seriesTitle` TEXT NOT NULL DEFAULT '', `seriesCoverUrl` TEXT, PRIMARY KEY(`bookRemoteId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `shelves` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `sources` TEXT NOT NULL, `defaultContentType` TEXT)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `series_overrides` (`sourceId` INTEGER NOT NULL, `seriesRemoteId` TEXT NOT NULL, `contentType` TEXT NOT NULL, PRIMARY KEY(`sourceId`, `seriesRemoteId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `read_progress` (`bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, `page` INTEGER NOT NULL, `completed` INTEGER NOT NULL, `totalPages` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`bookRemoteId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `color_profiles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `saturation` REAL NOT NULL, `contrast` REAL NOT NULL, `brightness` REAL NOT NULL, `blackPoint` REAL NOT NULL, `whitePoint` REAL NOT NULL, `gamma` REAL NOT NULL, `sharpenAmount` REAL NOT NULL, `sharpenRadius` INTEGER NOT NULL, `ditherMode` TEXT NOT NULL, `ditherLevels` INTEGER NOT NULL, `builtIn` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `novel_progress` (`sourceId` INTEGER NOT NULL, `bookId` TEXT NOT NULL, `anchor` TEXT NOT NULL, `fraction` REAL NOT NULL, `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`sourceId`, `bookId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `collections` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `collection_members` (`rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `collectionId` INTEGER NOT NULL, `sourceId` INTEGER NOT NULL, `remoteId` TEXT NOT NULL, `title` TEXT NOT NULL, `position` INTEGER NOT NULL)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_members_collectionId` ON `collection_members` (`collectionId`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `collection_sync_links` (`collectionId` INTEGER NOT NULL, `sourceId` INTEGER NOT NULL, `remoteCollectionId` TEXT, `status` TEXT NOT NULL, `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`collectionId`, `sourceId`))")
                    db.execSQL("INSERT INTO `color_profiles` (`id`,`name`,`saturation`,`contrast`,`brightness`,`blackPoint`,`whitePoint`,`gamma`,`sharpenAmount`,`sharpenRadius`,`ditherMode`,`ditherLevels`,`builtIn`) VALUES (99,'Bestand',1.0,1.0,0.0,0.0,1.0,1.0,0.0,1,'NONE',16,0)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()
    }
}
```

- [ ] **Step 6b: Run migration test (emulator/Boox running)**

Run: `./gradlew :data:connectedDebugAndroidTest --tests "com.komgareader.data.db.Migration15To16Test"`
Expected: PASS — existing profile survives, `pluginPackage` NULL.

- [ ] **Step 7: Full data unit tests green**

Run: `./gradlew :data:testDebugUnitTest`
Expected: PASS (mapping extension breaks nothing; `ColorPresetImporterTest` stays green).

- [ ] **Step 8: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/Entities.kt data/src/main/kotlin/com/komgareader/data/db/ColorProfileDao.kt data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt data/src/main/kotlin/com/komgareader/data/di/DataModule.kt data/src/main/kotlin/com/komgareader/data/repository/RoomColorProfileRepository.kt data/src/androidTest/kotlin/com/komgareader/data/db/Migration15To16Test.kt
git commit -m "feat(data): color_profiles.pluginPackage column (migration 15->16) + deleteByPluginPackage"
```

---

## Task 5: app — purer Prune-Planer (test-driven)

On tab re-scan: which tagged preset packages and which plugin source connections are no longer installed? Pure function → unit-tested (functional core).

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginPrune.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/plugins/PluginPruneTest.kt`

- [ ] **Step 1: write a failing test**

`PluginPruneTest.kt`:

```kotlin
package com.komgareader.app.ui.plugins

import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.ServerConfig
import kotlin.test.Test
import kotlin.test.assertEquals

class PluginPruneTest {

    private fun pluginConfig(id: Long, pkg: String) = ServerConfig(
        name = "P", baseUrl = "", kind = SourceKind.PLUGIN,
        extras = mapOf("__pkg" to pkg, "__entry" to "E", "__sig" to "S"), id = id,
    )

    @Test
    fun dropsTaggedPresetPackagesThatAreNoLongerInstalled() {
        val plan = planPluginPrune(
            installedPackages = setOf("com.keep"),
            taggedPresetPackages = listOf("com.keep", "com.gone"),
            pluginSourceConfigs = emptyList(),
        )
        assertEquals(listOf("com.gone"), plan.presetPackagesToDrop)
        assertEquals(emptyList(), plan.sourceConfigIdsToRemove)
    }

    @Test
    fun removesPluginSourceConfigsWhoseApkVanished() {
        val plan = planPluginPrune(
            installedPackages = setOf("com.live"),
            taggedPresetPackages = emptyList(),
            pluginSourceConfigs = listOf(pluginConfig(1, "com.live"), pluginConfig(2, "com.dead")),
        )
        assertEquals(emptyList(), plan.presetPackagesToDrop)
        assertEquals(listOf(2L), plan.sourceConfigIdsToRemove)
    }

    @Test
    fun keepsEverythingWhenAllInstalled() {
        val plan = planPluginPrune(
            installedPackages = setOf("a", "b"),
            taggedPresetPackages = listOf("a"),
            pluginSourceConfigs = listOf(pluginConfig(1, "b")),
        )
        assertEquals(emptyList(), plan.presetPackagesToDrop)
        assertEquals(emptyList(), plan.sourceConfigIdsToRemove)
    }

    @Test
    fun deduplicatesPresetPackages() {
        val plan = planPluginPrune(
            installedPackages = emptySet(),
            taggedPresetPackages = listOf("com.gone", "com.gone"),
            pluginSourceConfigs = emptyList(),
        )
        assertEquals(listOf("com.gone"), plan.presetPackagesToDrop)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.plugins.PluginPruneTest"`
Expected: FAIL — `planPluginPrune` / `PrunePlan` not defined.

- [ ] **Step 3: implement**

`PluginPrune.kt`:

```kotlin
package com.komgareader.app.ui.plugins

import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.ServerConfig

/** What must be cleaned up on re-scan because the associated plugin APK was uninstalled. */
data class PrunePlan(
    val presetPackagesToDrop: List<String>,
    val sourceConfigIdsToRemove: List<Long>,
)

/**
 * Pure cleanup planner for uninstalled plugin APKs (uninstall delivers no reliable
 * callback → re-scan on tab `onResume`). [installedPackages] = currently installed, ABI-
 * compatible plugin packages (sources ∪ presets). Everything that is tagged/configured in the DB,
 * but is no longer installed, it is marked for cleanup.
 */
fun planPluginPrune(
    installedPackages: Set<String>,
    taggedPresetPackages: List<String>,
    pluginSourceConfigs: List<ServerConfig>,
): PrunePlan {
    val presetDrop = taggedPresetPackages.distinct().filter { it !in installedPackages }
    val sourceRemove = pluginSourceConfigs
        .filter { it.kind == SourceKind.PLUGIN }
        .filter { (it.extras["__pkg"] ?: return@filter false) !in installedPackages }
        .map { it.id }
    return PrunePlan(presetDrop, sourceRemove)
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.plugins.PluginPruneTest"`
Expected: PASS (4 tests green).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginPrune.kt app/src/test/kotlin/com/komgareader/app/ui/plugins/PluginPruneTest.kt
git commit -m "feat(app): pure planPluginPrune for uninstalled-plugin cleanup"
```

---

## Task 6: app — Extract plugin source flow composables from Settings

Before the second variant (Plugins tab), centralize the shared parts (`shared-structure-before-variants`): move `PluginTofuModal`, `PluginConfigModal`, `PluginInfoRow` from `SettingsContent.kt` into their own file — behavior-preserving, both callers use the same composables.

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginSourceFlow.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt`

- [ ] **Step 1: Move flow composables to a new file**

Cut the three private composables **`PluginTofuModal`**, **`PluginConfigModal`** and **`PluginInfoRow`** completely out of `SettingsContent.kt` (incl. their KDoc) and insert them into `PluginSourceFlow.kt` — there as **`internal`** (usable across packages: `com.komgareader.app.ui.plugins`). File header:

```kotlin
package com.komgareader.app.ui.plugins

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.EinkModal
import com.komgareader.app.ui.settings.PluginConfigForm
import com.komgareader.app.ui.settings.rememberPluginFormState
import com.komgareader.plugin.host.DiscoveredPlugin
```

The three composables get visibility `internal` instead of `private`. Content/logic remain **unchanged** (behavior-preserving). If further imports are needed (e.g. `androidx.compose.foundation.layout.padding`, `dp`), take them from the original imports of `SettingsContent.kt`.

> `PluginConfigForm`/`rememberPluginFormState` stay in `app/ui/settings/PluginConfigForm.kt` (public) — the new flow imports them from there. Do not move.

- [ ] **Step 2: Remove the moved composables from `SettingsContent.kt`**

Delete the `PluginTofuModal`/`PluginConfigModal`/`PluginInfoRow` definitions moved in step 1 from `SettingsContent.kt`. (The `ConnectionModal.PluginTofu/PluginConfig` branches are removed in Task 8 — in this task `SettingsContent` still builds against them, so here import the composables as `internal` from `ui.plugins` so it compiles:)

Add import in `SettingsContent.kt`:
```kotlin
import com.komgareader.app.ui.plugins.PluginTofuModal
import com.komgareader.app.ui.plugins.PluginConfigModal
```

- [ ] **Step 3: Verify build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL — pure move, no behavior change.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginSourceFlow.kt app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt
git commit -m "refactor(app): extract plugin-source TOFU/config modals to shared ui.plugins.PluginSourceFlow"
```

---

## Task 7: app — `PluginsViewModel`

Hosts discovery (sources + presets), the moved source add (`addPluginSource`), preset import/removal and the re-scan prune. Moves this responsibility out of `SettingsViewModel`.

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt`

- [ ] **Step 1: write the ViewModel**

```kotlin
package com.komgareader.app.ui.plugins

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.komgareader.app.data.CollectionSyncManager
import com.komgareader.app.data.SourceRegistration
import com.komgareader.data.plugin.ColorPresetImporter
import com.komgareader.domain.model.ColorProfile
import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.CollectionRepository
import com.komgareader.domain.repository.ColorProfileRepository
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.plugin.ColorPresetSpec
import com.komgareader.plugin.host.DiscoveredPlugin
import com.komgareader.plugin.host.DiscoveredPresetPlugin
import com.komgareader.plugin.host.PluginHost
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PluginsViewModel @Inject constructor(
    private val pluginHost: PluginHost,
    private val servers: ServerRepository,
    private val registration: SourceRegistration,
    private val collections: CollectionRepository,
    private val colorProfiles: ColorProfileRepository,
    private val sync: CollectionSyncManager,
) : ViewModel() {

    private val _sources = MutableStateFlow<List<DiscoveredPlugin>>(emptyList())
    val sources: StateFlow<List<DiscoveredPlugin>> = _sources.asStateFlow()

    private val _presetPlugins = MutableStateFlow<List<DiscoveredPresetPlugin>>(emptyList())
    val presetPlugins: StateFlow<List<DiscoveredPresetPlugin>> = _presetPlugins.asStateFlow()

    /** All profiles (for the "already imported?" comparison per preset plugin by (pkg, name)). */
    val profiles = colorProfiles.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Re-scan when the tab opens/`onResume`: rediscover sources + presets, then clean up
     * what belongs to uninstalled plugin APKs (uninstall has no reliable callback).
     */
    fun refresh() = viewModelScope.launch {
        val srcs = runCatching { pluginHost.discoverPlugins() }.getOrDefault(emptyList())
        val presets = runCatching { pluginHost.discoverColorPresetPlugins() }.getOrDefault(emptyList())
        _sources.value = srcs
        _presetPlugins.value = presets

        val installed = (srcs.map { it.packageName } + presets.map { it.packageName }).toSet()
        val taggedPkgs = profiles.value.mapNotNull { it.pluginPackage }
        val pluginConfigs = servers.configs.first().filter { it.kind == SourceKind.PLUGIN }
        val plan = planPluginPrune(installed, taggedPkgs, pluginConfigs)
        plan.presetPackagesToDrop.forEach { colorProfiles.deleteByPluginPackage(it) }
        plan.sourceConfigIdsToRemove.forEach { id ->
            val cfg = pluginConfigs.firstOrNull { it.id == id }
            servers.remove(id)
            cfg?.let { registration.sourceIdOf(it) }?.let { collections.removeSource(it) }
        }
    }.let {}

    /**
     * Persists a confirmed plugin source as [ServerConfig] (kind = PLUGIN). Extras carry
     * besides the user values, the reserved wiring keys `__pkg`/`__entry`/`__sig` (TOFU pin).
     * Moved from SettingsViewModel — the add flow now lives in the plugin tab.
     */
    fun addPluginSource(plugin: DiscoveredPlugin, values: Map<String, String>) = viewModelScope.launch {
        servers.save(
            ServerConfig(
                name = plugin.metadata.displayName,
                baseUrl = values["url"]?.trim() ?: "",
                kind = SourceKind.PLUGIN,
                extras = values + mapOf(
                    "__pkg" to plugin.packageName,
                    "__entry" to plugin.entryClass,
                    "__sig" to plugin.signatureSha256,
                ),
            )
        )
        runCatching { sync.pullOnlySync() }
    }.let {}

    /** True if a profile with [name] was already imported from [pkg] (matched by tag+name). */
    fun isImported(pkg: String, name: String): Boolean =
        profiles.value.any { it.pluginPackage == pkg && it.name == name }

    /**
     * Imports a preset of a plugin as a tagged, locked profile (builtIn stays false,
     * but `pluginPackage` marks it as plugin-owned → not editable in the UI). Incompatible/
     * broken specs are silently discarded (ABI/value validation in ColorPresetImporter).
     */
    fun importPreset(pkg: String, spec: ColorPresetSpec) = viewModelScope.launch {
        val profile = ColorPresetImporter.toProfileOrNull(spec) ?: return@launch
        colorProfiles.upsert(profile.copy(pluginPackage = pkg))
    }.let {}

    /** Removes an individually imported plugin profile again (by id). */
    fun removeImportedProfile(profile: ColorProfile) = viewModelScope.launch {
        colorProfiles.delete(profile.id)
    }.let {}
}
```

> Note seam/importer: `RoomColorProfileRepository.upsert` requires `!builtIn` — plugin profiles are `builtIn = false` (✓). The "lock" (no editing) is a pure UI property via `pluginPackage != null`.

- [ ] **Step 2: Verify build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt
git commit -m "feat(app): PluginsViewModel (discover sources+presets, add source, import preset, prune)"
```

---

## Task 8: app — free `SettingsViewModel` + `SettingsContent` from plugins

"Add server" now only offers Komga/OPDS; the plugin flow lives in the tab.

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt`

- [ ] **Step 1: Remove plugin members from `SettingsViewModel`**

Delete: the `pluginHost: PluginHost` constructor parameter, `_discoveredPlugins`/`discoveredPlugins`, `refreshDiscoveredPlugins()`, `addPluginSource(...)` and the imports `com.komgareader.plugin.host.DiscoveredPlugin` + `com.komgareader.plugin.host.PluginHost`. `removeServer` (uses `registration`/`collections`) **stays** — it also cleans up plugin sources removed via the Settings server-list path.

- [ ] **Step 2: `SettingsContent` — remove plugin picker + plugin modal branches**

In `ConnectionSettingsContent`:
- Entferne `val discoveredPlugins by viewModel.discoveredPlugins.collectAsState()`.
- In the `+` `onClick` (line ~110) remove the `viewModel.refreshDiscoveredPlugins()` call; only `modal = ConnectionModal.Add` remains.
- In the `when (val mode = modal)`: **delete** the branches `is ConnectionModal.PluginTofu` and `is ConnectionModal.PluginConfig`.
- `AddConnectionModal` call: remove the parameters `discoveredPlugins = …` and `onPickPlugin = …`.

In `ConnectionModal` (sealed interface): **delete** the cases `PluginTofu` and `PluginConfig`.

In `AddConnectionModal`: remove the parameters `discoveredPlugins: List<DiscoveredPlugin>` and `onPickPlugin: (DiscoveredPlugin) -> Unit` from the signature **and** delete the whole `if (discoveredPlugins.isNotEmpty()) { … }` block (the plugin picker list, lines ~276–288).

Remove now-unused imports in `SettingsContent.kt`: `com.komgareader.plugin.host.DiscoveredPlugin`, `com.komgareader.app.ui.plugins.PluginTofuModal`, `com.komgareader.app.ui.plugins.PluginConfigModal` (from Task 6 Step 2 — removed again here because Settings no longer calls them).

- [ ] **Step 3: Verify build + existing Settings unit tests**

Run: `./gradlew :app:compileDebugKotlin && ./gradlew :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL; existing tests green (no test checks the removed plugin members; if a test references `addPluginSource`/`discoveredPlugins` on `SettingsViewModel`, move it to `PluginsViewModel`).

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt
git commit -m "refactor(app): move plugin-source add-flow out of Settings (Komga/OPDS only)"
```

---

## Task 9: app — i18n keys (new + remove import keys)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`

- [ ] **Step 1: Declare new keys in the interface + remove import keys**

Im `interface Strings`:
- **Remove:** `val pluginsComingSoon`, `val colorFilterImportPreset`, `val colorFilterImportError`.
- **Add** (with the other plugin keys, after `pluginTrustConfirm`):

```kotlin
    val pluginTabSourceLabel: String      // type label "Source"
    val pluginTabPresetLabel: String      // type label "Color profiles"
    val pluginTabEmpty: String            // list empty
    val pluginTabReposHint: String        // "+" / repo browser follows (P2)
    val pluginConfigure: String           // ⚙ contentDescription
    val pluginUninstall: String           // 🗑 contentDescription
    val pluginPresetsTitle: String        // title of the preset detail modal
    val pluginPresetImport: String        // "Import"
    val pluginPresetRemove: String        // "Remove"
    val pluginPresetImported: String      // status "Imported"
```

- [ ] **Step 2: DE-Implementierung (`object De`) adapt**

- **Remove:** `override val pluginsComingSoon`, `override val colorFilterImportPreset`, `override val colorFilterImportError`.
- **Add:**

```kotlin
    override val pluginTabSourceLabel = "Source"
    override val pluginTabPresetLabel = "Color profiles"
    override val pluginTabEmpty = "No plugins installed."
    override val pluginTabReposHint = "Plugin repositories for searching and installing will follow in a later update."
    override val pluginConfigure = "Configure"
    override val pluginUninstall = "Remove"
    override val pluginPresetsTitle = "Color profiles"
    override val pluginPresetImport = "Import"
    override val pluginPresetRemove = "Remove"
    override val pluginPresetImported = "Imported"
```

- [ ] **Step 3: EN-Implementierung (`object En`) adapt**

- **Remove:** the three `override`s as in DE.
- **Add:**

```kotlin
    override val pluginTabSourceLabel = "Source"
    override val pluginTabPresetLabel = "Color profiles"
    override val pluginTabEmpty = "No plugins installed."
    override val pluginTabReposHint = "Plugin repositories for searching and installing are coming in a later update."
    override val pluginConfigure = "Configure"
    override val pluginUninstall = "Remove"
    override val pluginPresetsTitle = "Color profiles"
    override val pluginPresetImport = "Import"
    override val pluginPresetRemove = "Remove"
    override val pluginPresetImported = "Imported"
```

- [ ] **Step 4: Verify build (compile-time parity)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL — both `object`s fully implement the interface (missing/extra keys = compile error).

> `pluginsComingSoon`/`colorFilterImportPreset`/`colorFilterImportError` are no longer referenced by any file (PluginsScreen is rewritten in Task 10, the color-filter import is removed in Task 11). If this step runs before Task 10/11, you get "unresolved reference" in `PluginsScreen.kt`/`ColorFilterSettingsContent.kt` — the order is Task 9 → 10 → 11 in ONE continuous run; only commit Task 9 after a green `:app:compileDebugKotlin` at the end of Task 11, OR run Task 10+11 immediately after. For clean commits: merging Task 9 last is not required — the build only needs to be green at the end of the sequence.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "i18n: plugin-tab strings; drop color-filter import-UI keys"
```

---

## Task 10: app — `PluginsScreen` (actual UI)

List of installed plugins (sources + presets), each row ⚙ + 🗑; source ⚙ starts the shared TOFU→Config flow; preset ⚙ opens a preset detail modal (import/remove); 🗑 uninstalls via OS intent; re-scan on `onResume`.

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt`

- [ ] **Step 1: Rewrite PluginsScreen**

```kotlin
package com.komgareader.app.ui.plugins

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.EinkInfoDialog
import com.komgareader.app.ui.icons.AppIcons
import com.komgareader.app.ui.theme.EinkTokens
import com.komgareader.plugin.ColorPresetSpec
import com.komgareader.plugin.host.DiscoveredPlugin
import com.komgareader.plugin.host.DiscoveredPresetPlugin

/**
 * Plugins tab (`HomeScreen` TAB_PLUGINS, content-only — TopBar provides HomeScreen). Lists INSTALLED
 * Plugin-APKs (sources + data-only color presets). E-ink: flat, 1.5px border, Lucide via AppIcons,
 * no animation. ⚙ configures (source: TOFU→config flow; preset: import detail), 🗑 uninstalls
 * via OS intent. Cleanup of uninstalled plugins runs via re-scan on `onResume` (no intent callback).
 */
@Composable
fun PluginsScreen(modifier: Modifier = Modifier, viewModel: PluginsViewModel = hiltViewModel()) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val sources by viewModel.sources.collectAsState()
    val presets by viewModel.presetPlugins.collectAsState()

    // Re-scan when the tab becomes visible (ON_RESUME) — detects new installations + prunes uninstalled ones.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Flow state: selected source (TOFU→Config) or preset plugin (detail). Exactly one open.
    var tofuFor by remember { mutableStateOf<DiscoveredPlugin?>(null) }
    var configFor by remember { mutableStateOf<DiscoveredPlugin?>(null) }
    var presetDetailFor by remember { mutableStateOf<DiscoveredPresetPlugin?>(null) }

    fun uninstall(pkg: String) {
        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sources.isEmpty() && presets.isEmpty()) {
            Text(
                s.pluginTabEmpty,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        sources.forEach { src ->
            PluginRow(
                title = src.metadata.displayName,
                typeLabel = s.pluginTabSourceLabel,
                abiVersion = src.abiVersion,
                configureLabel = s.pluginConfigure,
                uninstallLabel = s.pluginUninstall,
                onConfigure = { tofuFor = src },
                onUninstall = { uninstall(src.packageName) },
            )
        }
        presets.forEach { p ->
            PluginRow(
                title = p.displayName,
                typeLabel = s.pluginTabPresetLabel,
                abiVersion = p.abiVersion,
                configureLabel = s.pluginConfigure,
                uninstallLabel = s.pluginUninstall,
                onConfigure = { presetDetailFor = p },
                onUninstall = { uninstall(p.packageName) },
            )
        }
        // P2 note (repo browser + search + install to follow) — no repo code in P1.
        Text(
            s.pluginTabReposHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }

    // Source flow: TOFU confirmation → config form → addPluginSource. Exactly one modal at a time.
    tofuFor?.let { plugin ->
        PluginTofuModal(
            plugin = plugin,
            onDismiss = { tofuFor = null },
            onConfirm = { tofuFor = null; configFor = plugin },
        )
    }
    configFor?.let { plugin ->
        PluginConfigModal(
            plugin = plugin,
            onDismiss = { configFor = null },
            onSubmit = { values -> viewModel.addPluginSource(plugin, values); configFor = null },
        )
    }

    // Preset detail: import/remove presets of this plugin (locked = read-only, like built-in).
    presetDetailFor?.let { p ->
        EinkInfoDialog(title = s.pluginPresetsTitle, onDismiss = { presetDetailFor = null }, closeLabel = s.close) {
            p.presets.forEach { spec ->
                PresetImportRow(
                    spec = spec,
                    imported = viewModel.isImported(p.packageName, spec.name),
                    importLabel = s.pluginPresetImport,
                    removeLabel = s.pluginPresetRemove,
                    importedLabel = s.pluginPresetImported,
                    onImport = { viewModel.importPreset(p.packageName, spec) },
                    onRemove = {
                        viewModel.profiles.value
                            .firstOrNull { it.pluginPackage == p.packageName && it.name == spec.name }
                            ?.let { viewModel.removeImportedProfile(it) }
                    },
                )
            }
        }
    }
}

/** A plugin row: name + type label + ABI on the left, ⚙ + 🗑 on the right. Flat, 1.5px border, no animation. */
@Composable
private fun PluginRow(
    title: String,
    typeLabel: String,
    abiVersion: Int,
    configureLabel: String,
    uninstallLabel: String,
    onConfigure: () -> Unit,
    onUninstall: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                "$typeLabel · ABI $abiVersion",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onConfigure) {
            Icon(AppIcons.Settings, contentDescription = configureLabel, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onUninstall) {
            Icon(AppIcons.Delete, contentDescription = uninstallLabel, modifier = Modifier.size(22.dp))
        }
    }
}

/** A preset in the detail modal: name on the left, import/remove action on the right. */
@Composable
private fun PresetImportRow(
    spec: ColorPresetSpec,
    imported: Boolean,
    importLabel: String,
    removeLabel: String,
    importedLabel: String,
    onImport: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(spec.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (imported) {
            Text(
                importedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
            IconButton(onClick = onRemove) {
                Icon(AppIcons.Delete, contentDescription = removeLabel, modifier = Modifier.size(20.dp))
            }
        } else {
            IconButton(onClick = onImport) {
                Icon(AppIcons.Download, contentDescription = importLabel, modifier = Modifier.size(20.dp))
            }
        }
    }
}
```

> `PluginTofuModal`/`PluginConfigModal` are the `internal` composables extracted to `ui.plugins` in Task 6 (same package → no import needed). `s.close` already exists.

- [ ] **Step 2: Verify build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. (`PluginsScreen()` is called in `HomeScreen` without arguments — the `viewModel` default via `hiltViewModel()` covers that; the `HomeScreen` call site remains unchanged.)

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt
git commit -m "feat(app): real Plugins tab — list installed source/preset plugins, configure, uninstall"
```

---

## Task 11: app — remove bespoke color-filter import UI

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterSettingsContent.kt`

- [ ] **Step 1: `ColorFilterViewModel` — import logic out**

Remove: `_importError`/`importError`/`dismissImportError`, the whole `importPresetJson(json)` function and the now-unused imports `com.komgareader.data.plugin.ColorPresetImporter` and `com.komgareader.plugin.ColorPresetSpec`. The rest of the ViewModel (profiles/editor/preview) remains unchanged.

- [ ] **Step 2: `ColorFilterSettingsContent` — import UI out**

Entferne:
- `val importError by viewModel.importError.collectAsState()` (line ~90).
- the `importLauncher` block (`rememberLauncherForActivityResult(OpenDocument())`, lines ~100–108).
- the "Import preset" `EinkOutlinedButton` block at the end of `SettingsGroup(s.colorFilterProfiles, …)` (lines ~241–247).
- the import-error dialog `if (importError) { EinkInfoDialog(… s.colorFilterImportError …) }` (lines ~377–381).
- now-unused imports: `androidx.activity.compose.rememberLauncherForActivityResult`, `androidx.activity.result.contract.ActivityResultContracts`, `com.komgareader.app.ui.components.EinkOutlinedButton` (only if unused elsewhere in the file — check; still used in the editor action row → **keep**). `LocalContext`/`ctx` is still needed for the preview `ImageRequest.Builder(ctx)` → **keep**.

> Note: `EinkOutlinedButton` and `ctx`/`LocalContext` stay (used elsewhere). Only `rememberLauncherForActivityResult` + `ActivityResultContracts` become unused → remove.

- [ ] **Step 3: Verify build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL — no more references to `colorFilterImportPreset`/`colorFilterImportError`/`importPresetJson`.

- [ ] **Step 4: Full app unit tests + lint gate**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterViewModel.kt app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterSettingsContent.kt
git commit -m "refactor(app): remove bespoke color-filter JSON import UI (presets come from plugins now)"
```

---

## Task 12: Example preset plugin (`plugin/komga-eink-preset-kindle/`)**

Own git repo under `plugin/` (gitignored). Minimal APK, **pure data** — manifest + asset, **no** code, **no** dependency (not even `plugin-sdk`).

**Files (in the separate Repo `plugin/komga-eink-preset-kindle/`):**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle/` (wrapper copied), `app/build.gradle.kts`
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/assets/color_presets.json`

- [ ] **Step 1: Repo + Gradle scaffold**

```bash
mkdir -p plugin/komga-eink-preset-kindle/app/src/main/assets
cd plugin/komga-eink-preset-kindle && git init
cp -r ../komga-kavita-source/gradle ./gradle 2>/dev/null || cp -r ../../gradle ./gradle
cp ../../gradlew ../../gradlew.bat ./ 2>/dev/null || true
```

> If no existing plugin repo is available to copy: run `gradle wrapper` in the new repo.

`settings.gradle.kts`:
```kotlin
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "komga-eink-preset-kindle"
include(":app")
```

Root `build.gradle.kts`:
```kotlin
plugins {
    id("com.android.application") version "8.5.2" apply false
}
```

`app/build.gradle.kts` (data-only — no Kotlin/Compose/SDK dependency needed):
```kotlin
plugins { id("com.android.application") }

android {
    namespace = "com.komgareader.preset.kindle"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.komgareader.preset.kindle"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
```

- [ ] **Step 2: Manifest with metadata keys**

`app/src/main/AndroidManifest.xml` — declares the asset + ABI; **no** activity, **no** code:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="Kindle E-Ink Presets" android:hasCode="false">
        <meta-data
            android:name="com.komgareader.plugin.COLOR_PRESETS"
            android:value="color_presets.json" />
        <meta-data
            android:name="com.komgareader.plugin.ABI_VERSION"
            android:value="1" />
    </application>
</manifest>
```

> `android:hasCode="false"` — data-only APK, no DEX. The host only reads the asset (flags 0).

- [ ] **Step 3: Preset-Asset**

`app/src/main/assets/color_presets.json` (two presets for a different E-ink — more muted saturation than Go-7):

```json
[
  { "abiVersion": 1, "name": "Kindle Warm", "saturation": 0.9, "contrast": 1.1, "brightness": 0.05 },
  { "abiVersion": 1, "name": "Kindle Mono", "saturation": 0.5, "contrast": 1.2, "brightness": 0.0 }
]
```

- [ ] **Step 4: build + install the debug APK**

Run (in the Plugin-Repo): `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL → `app/build/outputs/apk/debug/app-debug.apk`.

Run: `adb install -r plugin/komga-eink-preset-kindle/app/build/outputs/apk/debug/app-debug.apk`
Expected: `Success`.

- [ ] **Step 5: Commit (in the Plugin-Repo)**

```bash
cd plugin/komga-eink-preset-kindle && git add -A && git commit -m "feat: data-only Kindle E-Ink color-preset plugin (ABI 1)"
```

> The main repo commits **nothing** here (`plugin/` is gitignored).

---

## Task 13: E2E on emulator/Boox

Proves the whole chain manually (Compose UI; no automated instrumented test for the tab in P1).

- [ ] **Step 1: Build + install app, example APK installed**

Run: `./gradlew :app:installDebug`
Make sure: the example preset APK from Task 12 is installed (`adb shell pm list packages | grep preset.kindle`).

- [ ] **Step 2: Plugin-Tab shows the preset plugin**

Open app → "Plugins" tab. Expected: row "Kindle E-Ink Presets · Color profiles · ABI 1" with ⚙ and 🗑. Screenshot.

- [ ] **Step 3: Import presets**

⚙ on the preset row → "Color profiles" modal lists "Kindle Warm" + "Kindle Mono" with import icon. Import "Kindle Warm" → status switches to "Imported". Close modal.

- [ ] **Step 4: profiles visible in color filter + activatable + image filtered**

Settings → Color filter → profile dropdown contains "Kindle Warm". Select → preview cover becomes visibly warmer/desaturated filtered. Screenshot.

- [ ] **Step 5: Uninstall → Cascade-Prune**

Back to the plugin tab → 🗑 on the preset row → confirm OS uninstall dialog → back in the app (tab becomes `ON_RESUME` → `refresh()`). Expected: row disappears. Settings → Color filter: "Kindle Warm" is gone (re-scan prune via `deleteByPluginPackage`); if it was active, the filter now shows "Off" (fallback `OFF`). Screenshot.

- [ ] **Step 6: Settings "Add server" no longer shows a plugin picker**

Settings → Connections → "+": only Komga/OPDS form, no plugin list. Screenshot.

- [ ] **Step 7: Full build + all unit tests green**

Run: `./gradlew :plugin-host:testDebugUnitTest :domain:test :data:testDebugUnitTest :app:testDebugUnitTest`
Expected: PASS everywhere.

---

## Task 14: Memory + docs-match-code update

- [ ] **Step 1: Update memory**

In `plugin-host-kavita.md`, rewrite the "Subsystem 2 (Slice P1)" block from "in progress" to "built/E2E-green" (what is real: data-only preset discovery, plugin tab, import UI removed, example plugin, migration 15→16). Adjust the `MEMORY.md` pointer line accordingly. Note slice P2 (repo browser) as the next step.

- [ ] **Step 2: Commit**

```bash
git add docs/superpowers/plans/2026-06-11-plugin-tab-color-preset.md
git commit -m "docs(plan): plugin-tab + color-preset-plugin (P1) implementation plan"
```

(Memory files live outside the repo → no repo commit.)

---

## Self-Review

**spec coverage:**
- color preset as a data-only plugin (JSON asset, no code) → Task 1+2. ✓
- Plugin tab for installed plugins (sources + presets), ⚙ + 🗑 → Task 7+10. ✓
- ⚙ source = existing TOFU→Config flow → Task 6 (extraction) + 10. ✓
- ⚙ preset = import detail, tagged+locked, "already imported → remove" → Task 7 (`importPreset`/`isImported`/`removeImportedProfile`) + 10. ✓
- 🗑 = APK-Uninstall via OS-Intent + re-scan prune → Task 5 (purer Planer) + 10 (Intent + `onResume`). ✓
- Bespoke import UI out → Task 11. ✓
- Settings "Add server" Komga/OPDS only → Task 8. ✓
- `color_profiles.pluginPackage` + non-destructive migration + version bump → Task 4. ✓
- Example preset plugin → Task 12. ✓
- `+` = P2 placeholder/hint → Task 10 (`pluginTabReposHint`). ✓
- Tests (parsePresetSpecs pur, Migration androidTest, E2E) → Task 1, 4, 13. ✓
- Repo browser deliberately NOT in P1 → hint only. ✓

**Type consistency:** `DiscoveredPresetPlugin(packageName, displayName, abiVersion, presets)` used consistently in Task 2/7/10. `planPluginPrune`/`PrunePlan` with fields `presetPackagesToDrop`/`sourceConfigIdsToRemove` in Task 5/7. `deleteByPluginPackage(pkg)` consistent across domain/data/VM. `PluginManifestKeys.COLOR_PRESETS` in Task 1/2/12. `ColorProfile.pluginPackage` consistent across domain/data/VM/UI.

**Placeholder scan:** No "TODO/TBD/handle edge cases" — all code steps show complete code; all commands have expected output.
