# Plugin foundation + Kavita source plugin implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a runtime plugin loader (`plugin-host`) + extended ABI contract (`plugin-api`) and, as the first real consumer, a Kavita source plugin as a separate APK running alongside Komga via the existing seam A (`SourceManager`/`BrowsableSource`).

**Architecture:** `plugin-api` (pure JVM) re-exports the seam types via `api(project(":source-api"))` and declares `SourcePlugin`/`ConfigSchema`. `plugin-host` (Android lib) discovers plugin APKs via `PackageManager`, checks the 2-int ABI gate, loads them via a `createPackageContext` classloader (parent = host) and instantiates `SourcePlugin`. The host stores plugin config in `ServerConfig.extras` (keystore-encrypted) and wires the `SourceKind.PLUGIN` branch in `SourceRegistration`. The Kavita APK links `plugin-api` compileOnly and implements `BrowsableSource` + `SyncingSource`.

**Tech Stack:** Kotlin, Gradle (multi-module), Android (`plugin-host`/Kavita APK), Room (`extras` columns), Retrofit/OkHttp + kotlinx.serialization (Kavita), JUnit5 + MockWebServer (unit/contract), Compose (config form), Docker (Kavita E2E).

---

## File structure (decomposition)

**`plugin-api` (pure JVM, extend):**
- Modify: `plugin-api/build.gradle.kts` — `api(project(":source-api"))`, Maven-Publish.
- Create: `plugin-api/src/main/kotlin/com/komgareader/plugin/SourcePlugin.kt` — `SourcePlugin`, `PluginMetadata`.
- Create: `plugin-api/src/main/kotlin/com/komgareader/plugin/ConfigSchema.kt` — `ConfigSchema`, `ConfigField`, `FieldType`.

**`plugin-host` (new Android lib module):**
- Create: `plugin-host/build.gradle.kts`
- Create: `plugin-host/src/main/AndroidManifest.xml`
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt` — metadata key constants.
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/AbiGate.kt` — pure ABI-Gate (pur testable).
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginConfigHash.kt` — `configHash` (pur).
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredPlugin.kt` — data holder.
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt` — Discovery/Load/Instantiate (Android).
- Create: `plugin-host/src/test/kotlin/com/komgareader/plugin/host/AbiGateTest.kt`
- Create: `plugin-host/src/test/kotlin/com/komgareader/plugin/host/PluginConfigHashTest.kt`

**`domain` (model):**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/ServerRepository.kt` — `extras: Map<String,String>` in `ServerConfig`.

**`data` (persistence):**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/Entities.kt` — `ServerEntity` + `extrasCiphertext`/`extrasIv`.
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt` — `version = 15` + `MIGRATION_14_15`.
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomServerRepository.kt` — encrypt/decrypt extras.
- Modify: `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt` — register the migration.
- Create: `data/src/androidTest/kotlin/com/komgareader/data/db/Migration14To15Test.kt`

**`app` (Shell):**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/PluginConfigForm.kt` — generic Form aus `ConfigSchema`.
- Modify: `app/src/main/kotlin/com/komgareader/app/data/SourceRegistration.kt` — `SourceKind.PLUGIN`-branch.
- Modify: Settings "Add server" flow (`SettingsViewModel` + screen) — plugin picker + form.
- Modify: `app/build.gradle.kts` + `settings.gradle.kts` — `plugin-host` dependency/include.
- Create/Modify: DI module for `PluginHost` (context injection).

**Kavita plugin (`plugin/komga-kavita-source/`, own git repo, gitignored):**
- Own Gradle project, Android-App-APK. Details in Phase 6.

---

## Phase 1 — `plugin-api` extend + publish

### Task 1: `ConfigSchema`-types

**Files:**
- Create: `plugin-api/src/main/kotlin/com/komgareader/plugin/ConfigSchema.kt`

- [ ] **Step 1: Implement** (pure data, no test needed — data classes without logic)

```kotlin
package com.komgareader.plugin

/** Generic config schema that a plugin declares to the host (plugin plan: settings-per-plugin seed). */
data class ConfigSchema(val fields: List<ConfigField>)

data class ConfigField(
    /** Storage key in ServerConfig.extras. */
    val key: String,
    /** Label supplied by the plugin (already localized). */
    val label: String,
    val type: FieldType,
    val required: Boolean = true,
    val default: String = "",
)

enum class FieldType { TEXT, SECRET, URL, BOOL }
```

- [ ] **Step 2: Check build**

Run: `./gradlew :plugin-api:compileKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add plugin-api/src/main/kotlin/com/komgareader/plugin/ConfigSchema.kt
git commit -m "feat(plugin-api): generic ConfigSchema/ConfigField"
```

### Task 2: `SourcePlugin`-contract + `api(source-api)`

**Files:**
- Create: `plugin-api/src/main/kotlin/com/komgareader/plugin/SourcePlugin.kt`
- Modify: `plugin-api/build.gradle.kts`

- [ ] **Step 1: build.gradle.kts — source-api re-exportieren**

In `plugin-api/build.gradle.kts` replace the `dependencies` block line `implementation(project(":domain"))` with:

```kotlin
dependencies {
    // api(): re-exports the seam types (BrowsableSource & the touched domain models)
    // to plugin consumers. domain comes transitively via source-api.
    api(project(":source-api"))
    testImplementation(kotlin("test"))
}
```

- [ ] **Step 2: SourcePlugin implement**

```kotlin
package com.komgareader.plugin

import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.source.BrowsableSource

/**
 * Entry point of a source plugin APK (plugin type a). The host instantiates the class declared in the
 * manifest and calls [create] with the config values entered by the user.
 *
 * Classloader rule: the plugin links plugin-api COMPILE-ONLY — these classes come at
 * runtime from the host classloader (parent), never from the APK (else ClassCastException).
 */
interface SourcePlugin {
    val metadata: PluginMetadata
    fun configSchema(): ConfigSchema
    /** Creates the running source. Implementations may additionally implement SyncingSource. */
    fun create(config: Map<String, String>): BrowsableSource
}

data class PluginMetadata(
    val displayName: String,
    val kind: SourceKind = SourceKind.PLUGIN,
)
```

- [ ] **Step 3: Check build**

Run: `./gradlew :plugin-api:compileKotlin`
Expected: BUILD SUCCESSFUL (BrowsableSource resolvable from source-api)

- [ ] **Step 4: Commit**

```bash
git add plugin-api/src/main/kotlin/com/komgareader/plugin/SourcePlugin.kt plugin-api/build.gradle.kts
git commit -m "feat(plugin-api): SourcePlugin contract, re-exports seam types via api(source-api)"
```

### Task 3: Publish `plugin-api` to mavenLocal

**Files:**
- Modify: `plugin-api/build.gradle.kts`

- [ ] **Step 1: maven-publish-Plugin + coordinates**

In `plugin-api/build.gradle.kts` extend the `plugins` block at the top and add a `publishing` block at the bottom:

```kotlin
plugins {
    alias(libs.plugins.kotlin.jvm)
    `maven-publish`
    `java-library`
}

group = "com.komgareader"
version = "0.1.0"

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "plugin-api"
            from(components["java"])
        }
    }
}
```

- [ ] **Step 2: Publish + verify**

Run: `./gradlew :plugin-api:publishToMavenLocal && ls ~/.m2/repository/com/komgareader/plugin-api/0.1.0/`
Expected: `plugin-api-0.1.0.jar` present

- [ ] **Step 3: Commit**

```bash
git add plugin-api/build.gradle.kts
git commit -m "build(plugin-api): publishToMavenLocal (com.komgareader:plugin-api:0.1.0)"
```

---

## Phase 2 — `plugin-host` Loader + ABI-Gate

### Task 4: ABI-Gate (pur, test-driven)

**Files:**
- Create: `plugin-host/build.gradle.kts`
- Create: `plugin-host/src/main/AndroidManifest.xml`
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/AbiGate.kt`
- Test: `plugin-host/src/test/kotlin/com/komgareader/plugin/host/AbiGateTest.kt`

- [ ] **Step 1: module create (build + manifest + settings include)**

`plugin-host/build.gradle.kts` — Android lib, pattern like `eink-onyx`/`render-core` (Android lib modules in the project; read their `build.gradle.kts` as template). At least:

```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}
android {
    namespace = "com.komgareader.plugin.host"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions { jvmTarget = "21" }
}
dependencies {
    api(project(":plugin-api"))
    implementation(project(":source-api"))
    implementation(project(":domain"))
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
}
tasks.withType<Test> { useJUnitPlatform() }
```

`plugin-host/src/main/AndroidManifest.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest />
```

In `settings.gradle.kts` add: `include(":plugin-host")`

- [ ] **Step 2: write a failing test**

```kotlin
package com.komgareader.plugin.host

import com.komgareader.plugin.PluginAbi
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AbiGateTest {
    @Test fun `current ABI is compatible`() =
        assertTrue(AbiGate.isCompatible(PluginAbi.VERSION))

    @Test fun `min supported ABI is compatible`() =
        assertTrue(AbiGate.isCompatible(PluginAbi.MIN_SUPPORTED))

    @Test fun `too old is incompatible`() =
        assertFalse(AbiGate.isCompatible(PluginAbi.MIN_SUPPORTED - 1))

    @Test fun `too new is incompatible`() =
        assertFalse(AbiGate.isCompatible(PluginAbi.VERSION + 1))
}
```

- [ ] **Step 3: Run test (must fail)**

Run: `./gradlew :plugin-host:testDebugUnitTest --tests "*AbiGateTest"`
Expected: FAIL — `AbiGate` not defined

- [ ] **Step 4: AbiGate implement**

```kotlin
package com.komgareader.plugin.host

import com.komgareader.plugin.PluginAbi

/** Pure 2-int ABI gate (plugin plan decision 2). */
object AbiGate {
    fun isCompatible(abiVersion: Int): Boolean =
        abiVersion in PluginAbi.MIN_SUPPORTED..PluginAbi.VERSION
}
```

- [ ] **Step 5: Run test (must be green)**

Run: `./gradlew :plugin-host:testDebugUnitTest --tests "*AbiGateTest"`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add plugin-host settings.gradle.kts
git commit -m "feat(plugin-host): module + ABI-Gate (test-driven)"
```

### Task 5: `PluginConfigHash` (pur, test-driven)

**Files:**
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginConfigHash.kt`
- Test: `plugin-host/src/test/kotlin/com/komgareader/plugin/host/PluginConfigHashTest.kt`

- [ ] **Step 1: Failing Test**

```kotlin
package com.komgareader.plugin.host

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PluginConfigHashTest {
    @Test fun `same values yield the same hash regardless of order`() {
        val a = PluginConfigHash.of(mapOf("url" to "x", "apiKey" to "y"))
        val b = PluginConfigHash.of(mapOf("apiKey" to "y", "url" to "x"))
        assertEquals(a, b)
    }

    @Test fun `different values different hash`() {
        assertNotEquals(
            PluginConfigHash.of(mapOf("url" to "a")),
            PluginConfigHash.of(mapOf("url" to "b")),
        )
    }

    @Test fun `empty config yields stable hash`() =
        assertEquals(PluginConfigHash.of(emptyMap()), PluginConfigHash.of(emptyMap()))
}
```

- [ ] **Step 2: Run test (must fail)**

Run: `./gradlew :plugin-host:testDebugUnitTest --tests "*PluginConfigHashTest"`
Expected: FAIL — `PluginConfigHash` not defined

- [ ] **Step 3: implement**

```kotlin
package com.komgareader.plugin.host

import java.security.MessageDigest

/** Deterministic, order-independent hash of the config values (for the sourceId namespace). */
object PluginConfigHash {
    fun of(config: Map<String, String>): String {
        val canonical = config.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }
}
```

- [ ] **Step 4: Run test (green)**

Run: `./gradlew :plugin-host:testDebugUnitTest --tests "*PluginConfigHashTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginConfigHash.kt plugin-host/src/test/kotlin/com/komgareader/plugin/host/PluginConfigHashTest.kt
git commit -m "feat(plugin-host): deterministic PluginConfigHash (test-driven)"
```

### Task 6: Manifest keys + `DiscoveredPlugin`

**Files:**
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt`
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredPlugin.kt`

- [ ] **Step 1: implement**

```kotlin
// PluginManifestKeys.kt
package com.komgareader.plugin.host

/** Manifest metadata keys that a source plugin APK declares. */
object PluginManifestKeys {
    const val ENTRY_CLASS = "com.komgareader.plugin.SOURCE"   // value: fully qualified SourcePlugin class name
    const val ABI_VERSION = "com.komgareader.plugin.ABI_VERSION" // value: Int
}
```

```kotlin
// DiscoveredPlugin.kt
package com.komgareader.plugin.host

import com.komgareader.plugin.ConfigSchema
import com.komgareader.plugin.PluginMetadata

/** An installed, ABI-compatible source plugin (for the settings picker list). */
data class DiscoveredPlugin(
    val packageName: String,
    val abiVersion: Int,
    val metadata: PluginMetadata,
    val configSchema: ConfigSchema,
)
```

- [ ] **Step 2: Build**

Run: `./gradlew :plugin-host:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginManifestKeys.kt plugin-host/src/main/kotlin/com/komgareader/plugin/host/DiscoveredPlugin.kt
git commit -m "feat(plugin-host): manifest keys + DiscoveredPlugin holder"
```

### Task 7: `PluginHost` — Discovery/Load/Instantiate (Android)

**Files:**
- Create: `plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt`

> Android framework classes (`PackageManager`, `createPackageContext`) → no pure JUnit test. Verify via build + E2E (phase 7). Keep the logic small; the pure gate/hash are tested separately (Task 4/5).

- [ ] **Step 1: implement**

```kotlin
package com.komgareader.plugin.host

import android.content.Context
import android.content.pm.PackageManager
import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.source.SourceId
import com.komgareader.plugin.ConfigSchema
import com.komgareader.plugin.PluginMetadata
import com.komgareader.plugin.SourcePlugin

/**
 * Discovers, checks and loads source plugin APKs (plugin plan decisions 3–5).
 * Loads via a createPackageContext classloader with the host as parent — no DexClassLoader,
 * no downloaded .dex (the OS does signature/integrity at install time).
 */
class PluginHost(private val context: Context) {

    /** All installed, ABI-compatible source plugins. */
    fun discoverPlugins(): List<DiscoveredPlugin> {
        val pm = context.packageManager
        val packages = pm.getInstalledPackages(PackageManager.GET_META_DATA)
        return packages.mapNotNull { pkg ->
            val meta = pkg.applicationInfo?.metaData ?: return@mapNotNull null
            val entry = meta.getString(PluginManifestKeys.ENTRY_CLASS) ?: return@mapNotNull null
            val abi = meta.getInt(PluginManifestKeys.ABI_VERSION, -1)
            if (!AbiGate.isCompatible(abi)) return@mapNotNull null
            val plugin = instantiate(pkg.packageName, entry) ?: return@mapNotNull null
            DiscoveredPlugin(pkg.packageName, abi, plugin.metadata, plugin.configSchema())
        }
    }

    /** Creates the running BrowsableSource for a configured plugin source. */
    fun sourceFor(packageName: String, entryClass: String, config: Map<String, String>): BrowsableSource? {
        val plugin = instantiate(packageName, entryClass) ?: return null
        return plugin.create(config)
    }

    /** Stable sourceId for a plugin source (packageName + configHash as namespace). */
    fun sourceId(packageName: String, displayName: String, config: Map<String, String>): Long =
        SourceId.of(displayName, SourceKind.PLUGIN, "$packageName/${PluginConfigHash.of(config)}")

    private fun instantiate(packageName: String, entryClass: String): SourcePlugin? = runCatching {
        val flags = Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY
        val pluginContext = context.createPackageContext(packageName, flags)
        // Parent = host classloader → contract interfaces are the same classes (no ClassCastException).
        val clazz = pluginContext.classLoader.loadClass(entryClass)
        clazz.getDeclaredConstructor().newInstance() as SourcePlugin
    }.getOrNull()
}
```

- [ ] **Step 2: Build**

Run: `./gradlew :plugin-host:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add plugin-host/src/main/kotlin/com/komgareader/plugin/host/PluginHost.kt
git commit -m "feat(plugin-host): PluginHost Discovery/Load/Instantiate (createPackageContext)"
```

---

## Phase 3 — `ServerConfig.extras` + Migration

### Task 8: `ServerConfig.extras` in the domain model

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/ServerRepository.kt:12-25`

- [ ] **Step 1: Add field**

In `data class ServerConfig(...)` after `val kind: SourceKind = SourceKind.KOMGA,` add:

```kotlin
    /**
     * Plugin-specific config values (key→value from the plugin's ConfigSchema).
     * Empty for built-in sources (Komga/OPDS). SECRET fields are persisted
     * keystore-encrypted in :data (like apiKey).
     */
    val extras: Map<String, String> = emptyMap(),
```

(The existing `val id: Long = 0` stays the last field.)

- [ ] **Step 2: Build**

Run: `./gradlew :domain:compileKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/repository/ServerRepository.kt
git commit -m "feat(domain): ServerConfig.extras for plugin config"
```

### Task 9: Room migration 14→15 (nullable `extras` columns, ALTER ADD COLUMN)

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/Entities.kt` (ServerEntity)
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt`
- Test: `data/src/androidTest/kotlin/com/komgareader/data/db/Migration14To15Test.kt`

> **Migration rationale:** The `extras` columns are **nullable TEXT without DEFAULT** (encrypted JSON blob). For this case `ALTER TABLE ADD COLUMN` is correct and non-destructive — exactly the pattern of `MIGRATION_4_5` (nullable credential columns). The memory pitfall `room-migration-destructive-pitfall` only concerns **NON-NULL + DEFAULT** without a matching `@ColumnInfo`; that does not apply here. No recreate-table needed.

- [ ] **Step 1: ServerEntity extend**

In `Entities.kt`, add two nullable columns to `ServerEntity` (pattern like `apiKeyCiphertext`):

```kotlin
    val extrasCiphertext: String? = null,
    val extrasIv: String? = null,
```

- [ ] **Step 2: write a migration test (failing)**

```kotlin
package com.komgareader.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class Migration14To15Test {
    private val dbName = "migration-14-15-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate14To15_behaeltServerZeile_undFuegtExtrasSpaltenHinzu() {
        helper.createDatabase(dbName, 14).apply {
            execSQL("INSERT INTO server (id, name, baseUrl, kind) VALUES (1, 'Home', 'http://h', 'KOMGA')")
            close()
        }
        val db = helper.runMigrationsAndValidate(dbName, 15, true, MIGRATION_14_15)
        db.query("SELECT name, extrasCiphertext FROM server WHERE id = 1").use { c ->
            c.moveToFirst()
            assertEquals("Home", c.getString(0))
            assertEquals(true, c.isNull(1)) // new column, NULL for existing data
        }
    }
}
```

> Note: derive the exact columns of the v14 `server` table from the current `ServerEntity` (the INSERT must match v14 — fill any further NOT-NULL columns with values if needed). Read `ServerEntity` before writing.

- [ ] **Step 3: Run test (fails — migration missing)**

Run: `./gradlew :data:connectedDebugAndroidTest --tests "*Migration14To15Test"`
Expected: FAIL (MIGRATION_14_15 not defined / schema mismatch)

- [ ] **Step 4: Migration + Version**

In `AppDatabase.kt`: `version = 14` → `version = 15`. After `MIGRATION_4_5` (or at the end of the migrations) add:

```kotlin
/** v14 → v15: extras columns (keystore-encrypted JSON blob) for plugin source config. */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `server` ADD COLUMN `extrasCiphertext` TEXT")
        db.execSQL("ALTER TABLE `server` ADD COLUMN `extrasIv` TEXT")
    }
}
```

In `DataModule.kt` register `MIGRATION_14_15` in the `.addMigrations(...)` list of the Room builder (read the existing list + extend).

- [ ] **Step 5: Run test (green)**

Run: `./gradlew :data:connectedDebugAndroidTest --tests "*Migration14To15Test"`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/ data/src/main/kotlin/com/komgareader/data/di/DataModule.kt data/src/androidTest/kotlin/com/komgareader/data/db/Migration14To15Test.kt
git commit -m "feat(data): Room 14→15 extras columns for plugin config (ALTER ADD, nullable)"
```

### Task 10: Encrypt/decrypt extras in `RoomServerRepository`

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomServerRepository.kt`

> Read `RoomServerRepository` before writing: it already encapsulates the keystore encryption for `apiKey`/`password` (cipher/iv). Use the same helper for the `extras` JSON blob.

- [ ] **Step 1: Add mapping**

- ServerEntity→ServerConfig (read): decrypt `extrasCiphertext`/`extrasIv` with the existing keystore decrypt helper → JSON string → `Map<String,String>` (kotlinx.serialization `Json.decodeFromString<Map<String,String>>`). NULL/empty → `emptyMap()`.
- ServerConfig→ServerEntity (write): `extras.isEmpty()` → both columns `null`; otherwise `Json.encodeToString(extras)` → encrypt with the existing keystore encrypt helper → set cipher/iv.

Take the concrete helper names/signatures from the file (the same as for `apiKey`). `kotlinx.serialization.json.Json` is already available in `:data` (otherwise check the dependency).

- [ ] **Step 2: Build + existing data tests**

Run: `./gradlew :data:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, existing tests green

- [ ] **Step 3: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/repository/RoomServerRepository.kt
git commit -m "feat(data): persist extras keystore-encrypted (like apiKey)"
```

---

## Phase 4 — generic Config-Form (`app`)

### Task 11: `PluginConfigForm` Composable

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/PluginConfigForm.kt`

> Observe the E-ink design language + `animation-gating`: flat, 1.5px border, no animation, `i18n` for frame/buttons (the plugin supplies the field labels). Read the existing settings form composables as a style template (e.g. the "Add server" dialog).

- [ ] **Step 1: implement**

```kotlin
package com.komgareader.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import com.komgareader.plugin.ConfigField
import com.komgareader.plugin.ConfigSchema
import com.komgareader.plugin.FieldType

/**
 * Renders an input form generically from a plugin's [schema] — NO source-
 * specific code. [onSubmit] receives the values as a key→value map (= ServerConfig.extras).
 */
@Composable
fun PluginConfigForm(
    schema: ConfigSchema,
    onSubmit: (Map<String, String>) -> Unit,
) {
    val values = remember { mutableStateMapOf<String, String>() }
    // per ConfigField one control per FieldType:
    //   TEXT/URL → text field, SECRET → masked text field, BOOL → toggle (value "true"/"false").
    //   Pre-fill defaults from field.default. required fields empty → submit disabled.
    // Existing use E-Ink text-field/toggle components + BaseDialog footer buttons.
    // … (Compose UI per project components; fill values; submit → onSubmit(values.toMap()))
}
```

> This step is UI layout (visual). Take the concrete Compose controls from the project component catalog (`komga-eink-ui-polish` skill / existing settings dialogs) — do not reinvent them. Validation: all `required && type!=BOOL` non-empty → submit active.

- [ ] **Step 2: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/PluginConfigForm.kt
git commit -m "feat(app): generic PluginConfigForm aus ConfigSchema (E-Ink)"
```

### Task 12: Plugin picker in the "Add server" flow

**Files:**
- Modify: Settings ViewModel + "Add server" screen/dialog (beforehand `grep -rn "Add server\|addServer\|server_add" app/src` read).

- [ ] **Step 1: Discovery in Settings einbinden**

- Call `PluginHost.discoverPlugins()` in the SettingsViewModel (via DI), offer the result as a list: "Komga", "OPDS", + per discovered plugin (`metadata.displayName`).
- If the user picks a plugin → **TOFU confirmation:** show the `DiscoveredPlugin.signatureSha256` (cert digest) in a `BaseDialog` + let them confirm (once, "Trust this plugin?"). Only then show `PluginConfigForm(plugin.configSchema)`.
- Submit → persist `ServerConfig(name=displayName, kind=SourceKind.PLUGIN, extras=values + wiringKeys, baseUrl=values["url"] ?: "")` (via the existing addServer path). `baseUrl` best-effort from a URL field, otherwise empty (sourceId uses configHash, not baseUrl).
- **Reserved wiring keys in `extras`** so `SourceRegistration` finds them again: `__pkg` = packageName, `__entry` = entryClass, **`__sig` = the confirmed `signatureSha256` (pin)**. All `__` keys are filtered out before `plugin.create(...)` (not passed to the plugin).

- [ ] **Step 2: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/
git commit -m "feat(app): plugin selectable in 'Add server' + generic config form"
```

---

## Phase 5 — `SourceRegistration` PLUGIN-branch + DI

### Task 13: `PluginHost` per DI provide

**Files:**
- Modify: app DI module (beforehand `grep -rn "@Provides\|@Module" app/src/main/kotlin/com/komgareader/app/data` + read the `di` folder).
- Modify: `app/build.gradle.kts` (+ `implementation(project(":plugin-host"))`).

- [ ] **Step 1: Dependency + provider**

- `app/build.gradle.kts`: `implementation(project(":plugin-host"))`.
- Hilt provider: `@Provides @Singleton fun providePluginHost(@ApplicationContext ctx: Context) = PluginHost(ctx)`.

- [ ] **Step 2: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/build.gradle.kts app/src/main/kotlin/com/komgareader/app/
git commit -m "build(app): plugin-host dependency + PluginHost DI provider"
```

### Task 14: PLUGIN-branch in `SourceRegistration.build`

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/data/SourceRegistration.kt`

- [ ] **Step 1: PluginHost inject + branch**

Extend the `SourceRegistration` constructor with `private val pluginHost: PluginHost`. In `build(config)` the `when (config.kind)`:

```kotlin
        SourceKind.PLUGIN -> {
            val pkg = config.extras["__pkg"] ?: return null
            val entry = config.extras["__entry"] ?: return null
            val sig = config.extras["__sig"] ?: return null   // without pin do not load (TOFU)
            // do not pass reserved wiring keys on to the plugin
            val pluginConfig = config.extras.filterKeys { !it.startsWith("__") }
            // sourceFor verifies the current signature against the pin and only loads on match.
            pluginHost.sourceFor(pkg, entry, sig, pluginConfig)
        }
```

(Insert before `else -> komgaProvider.from(config)`.)

- [ ] **Step 2: Bestehenden SourceRegistrationTest adapt + Build**

Extend `SourceRegistration` constructor calls in tests/DI with the `pluginHost` parameter (the test may pass a `PluginHost` fake/mock).

Run: `./gradlew :app:testDebugUnitTest --tests "*SourceRegistrationTest" && ./gradlew :app:compileDebugKotlin`
Expected: PASS + BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/SourceRegistration.kt app/src/test/
git commit -m "feat(app): SourceRegistration PLUGIN branch via PluginHost (seam preserved)"
```

---

## Phase 6 — Kavita plugin APK (own repo)

### Task 15: Kavita plugin project create

**Files (outside the host git, in `plugin/komga-kavita-source/`):**
- Create: Gradle-Android-App-project + own `git init`.

- [ ] **Step 1: project + Git**

```bash
mkdir -p plugin/komga-kavita-source && cd plugin/komga-kavita-source && git init
```

Minimal Android app Gradle project (own `settings.gradle.kts`, `build.gradle.kts`, `app` module or single-module). Key points:
- `compileOnly("com.komgareader:plugin-api:0.1.0")` aus `mavenLocal()` (in `repositories { mavenLocal(); google(); mavenCentral() }`).
- Eigene Deps (packed): Retrofit, OkHttp, kotlinx.serialization, coroutines.
- `minSdk = 26`, JVM 21.

- [ ] **Step 2: manifest metadata**

`AndroidManifest.xml` in the `<application>`:

```xml
<meta-data android:name="com.komgareader.plugin.SOURCE"
    android:value="com.komgareader.plugin.kavita.KavitaSourcePlugin" />
<meta-data android:name="com.komgareader.plugin.ABI_VERSION"
    android:value="1" />
```

- [ ] **Step 3: Commit (in the Plugin-Repo)**

```bash
git add -A && git commit -m "chore: Kavita source plugin project scaffold (plugin-api compileOnly)"
```

### Task 16: Kavita-Auth + Retrofit-Client (test-driven MockWebServer)

**Files (Plugin-Repo):**
- Create: `.../kavita/KavitaApi.kt`, `.../kavita/KavitaAuth.kt` + test with MockWebServer.

- [ ] **Step 1: Failing Auth-Test (MockWebServer)**

Test: API key `x-api-key` → `POST /api/Plugin/authenticate` → response `{"token":"jwt..."}` → client sets `Authorization: Bearer jwt...` on follow-up requests. (Pin exact paths/fields against `https://raw.githubusercontent.com/Kareadita/Kavita/develop/openapi.json`.)

- [ ] **Step 2: Test fails** → `./gradlew test` (plugin repo) Expected: FAIL
- [ ] **Step 3: Implement auth + client** (OkHttp interceptor attaches the bearer token; renew token on 401).
- [ ] **Step 4: Test green** → `./gradlew test` Expected: PASS
- [ ] **Step 5: Commit** in the Plugin-Repo.

### Task 17: `BrowsableSource` + `SyncingSource` + Mapper (test-driven)

**Files (Plugin-Repo):**
- Create: `.../kavita/KavitaSource.kt`, `.../kavita/KavitaMapper.kt`, `.../kavita/KavitaSourcePlugin.kt` + Tests.

- [ ] **Step 1: Mapper test (set + empty/null)**

Kavita DTO→domain: Series/Volume/Chapter→`Series`/`Book`, pages→`PageRef`, progress→`ReadProgress`. Tests for present **and** missing fields (`ifBlank { null }` etc.).

- [ ] **Step 2: Contract tests (MockWebServer)** for `browse`/`search`/`books`/`seriesDetail`/`pages`/`openPage`/`coverBytes`/`downloadFile` + `pushProgress`/`pullProgress`/`setRead`.
- [ ] **Step 3: Implement** `KavitaSource : BrowsableSource, SyncingSource` with deterministic `id` (from `name`/PLUGIN/config). `KavitaSourcePlugin : SourcePlugin` with `configSchema = { url(URL), apiKey(SECRET) }` and `create(config)` → `KavitaSource`.
- [ ] **Step 4: Tests green** → `./gradlew test` Expected: PASS
- [ ] **Step 5: build the APK** → `./gradlew assembleDebug` Expected: APK in `build/outputs/apk/`.
- [ ] **Step 6: Commit** in the Plugin-Repo.

- [ ] **Step 7: Check APK hygiene (classloader pitfall)**

Verify that the `plugin-api`/`source-api`/`domain`-classes NOT in the APK (compileOnly):

Run: `unzip -l build/outputs/apk/debug/*.apk | grep -i "com/komgareader/domain\|com/komgareader/plugin/SourcePlugin" || echo "OK: contract classes not in APK"`
Expected: `OK: contract classes not in APK`

---

## Phase 7 — Docker-Kavita + E2E

### Task 18: Docker-Kavita boot + seed

- [ ] **Step 1: Container start**

Start the Kavita Docker image (`jvmilazz0/kavita` or similar official image) with a mapped data/manga directory. Place test content **that does not exist in the test Komga** (own series → proves distinguishable content). First-time setup (admin account) + create a library + generate an API key.

- [ ] **Step 2: Note API key + URL** for the E2E test.

- [ ] **Step 3: Document memory** (`local-test-kavita.md` analogous to `local-test-komga`): URL, API key, seed content, Docker command. Add a MEMORY.md line.

### Task 19: E2E mixed-source (Emulator)

**Files:**
- Modify/Create: `app/src/androidTest/.../MixedSourcesLiveTest.kt` (extend the existing one).

- [ ] **Step 1: Install the Kavita plugin APK on the emulator**

Run: `adb install plugin/komga-kavita-source/.../debug/*.apk`

- [ ] **Step 2: E2E-Test**

Komga + Kavita plugin registered at the same time (Kavita via `PluginHost`/`ServerConfig.extras`). Assert: `ActiveSource.all()` returns both sources; a Kavita series (seed-only) is visible; a page/file of the Kavita series is loaded via the seam (`openPage`/`downloadFile`). Proves mixed sources with distinguishable content.

- [ ] **Step 3: Run**

Run: `./gradlew :app:connectedDebugAndroidTest --tests "*MixedSourcesLiveTest"`
Expected: PASS

- [ ] **Step 4: Commit**

```bash
git add app/src/androidTest/
git commit -m "test(e2e): Komga + Kavita plugin mixed live verified"
```

---

## Phase 8 — update docs (docs-match-code)

### Task 20: Update rules + memory

- [ ] **Step 1: `architecture-seams.md`** — add a new actual state "Plugin loader (plugin-host) + source plugin ABI built, Kavita as first APK" (seam A, plugin readiness).
- [ ] **Step 2: `big-picture-and-goals.md`** — update the plugin plan (a) sources from "TODO/designed path" to "first APK live"; mark `plugin-host` as real.
- [ ] **Step 3: Memory** `project-komga-eink-reader` + link new `local-test-kavita`.
- [ ] **Step 4: Commit**

```bash
git add .claude/rules/ docs/
git commit -m "docs: plugin loader + Kavita source current state (docs-match-code)"
```

---

## Self-review note

- **Spec coverage:** ABI contract (T1–2), publish (T3), Loader/Gate (T4–7), extras+Migration (T8–10), Config-Form (T11–12), Wiring (T13–14), Kavita-APK (T15–17), Docker+E2E (T18–19), docs-match-code (T20). All spec sections covered.
- **Migration reconciliation:** the spec said "recreate table"; the plan uses `ALTER ADD COLUMN` for nullable columns (proven `MIGRATION_4_5` pattern). The spec note is adjusted (separately).
- **Type consistency:** `SourcePlugin.create(Map)`, `ConfigField{key,label,type,required,default}`, `PluginHost.sourceFor(pkg,entry,config)`/`sourceId(...)`, `extras` reserved keys `__pkg`/`__entry` used consistently.
- **Open reads (no phantom):** ServerEntity v14 columns (T9 test INSERT), keystore helper signatures (T10), Settings addServer path (T12), app DI module (T13), existing Compose controls (T11) — each marked "read before writing".
