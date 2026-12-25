# Unify plugins page + SyncCoordinator — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Combine plugin management + repo discovery on **one** page (Plugins tab) and bundle all sync/discovery triggers behind **one** `SyncCoordinator`.

**Architecture:** Three new, focused units: a **pure** filter function `visibleRows` (`:data`), a **`PluginCatalog`** (@Singleton, holds discovery state: local APK scan + repo fetch + install + prune — the merged I/O of both old ViewModels), and a **`SyncCoordinator`** (@Singleton, app-start latch + sync decisions, delegates to `CollectionSyncManager` + `PluginCatalog`). The Plugins-tab VM becomes thin (observes `PluginCatalog`, holds query/type filter). The separate repo browser page + route are removed.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, kotlinx.coroutines (StateFlow), JUnit (pure unit tests), emulator E2E (`eink_test`, local test Komga + Docker Kavita).

**Spec:** `docs/superpowers/specs/2026-06-11-plugins-page-unification-sync-coordinator-design.md`

---

## file structure

**New:**
- `data/src/main/kotlin/com/komgareader/data/plugin/repo/PluginCatalogFilter.kt` — pure `visibleRows` + types
- `data/src/test/kotlin/com/komgareader/data/plugin/repo/PluginCatalogFilterTest.kt`
- `app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt` — @Singleton discovery state/orchestration
- `app/src/main/kotlin/com/komgareader/app/data/SyncCoordinator.kt` — @Singleton sync seam
- `app/src/test/kotlin/com/komgareader/app/data/SyncCoordinatorTest.kt`

**Changed:**
- `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt` — thin, observes `PluginCatalog`
- `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt` — unified list (installed/divider/discovered) + type filter
- `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt` — TopBar TAB_PLUGINS: search-filter display + ⚙ + ⟳; repo-mgmt modal state
- `app/src/main/kotlin/com/komgareader/app/MainActivity.kt` — Route remove `plugin-repos`, remove `onOpenRepoBrowser`, `SyncCoordinator.onAppStart()` call
- `app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsViewModel.kt` — sync trigger → Coordinator
- `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt` — `pullOnlySync` → Coordinator
- `app/src/main/kotlin/com/komgareader/app/i18n/*` — new/renamed strings (filter chips, reload)

**Deleted:**
- `app/src/main/kotlin/com/komgareader/app/ui/plugins/repo/RepoBrowserScreen.kt`
- `app/src/main/kotlin/com/komgareader/app/ui/plugins/repo/RepoBrowserViewModel.kt`

**Moved (code from RepoBrowserViewModel):** `BrowserRow` moves to `PluginCatalogFilter.kt` (data); the `toRow()`/`install()`/`refresh()` logic moves to `PluginCatalog`.

---

## Phase 0 — Pure filter function (`:data`, test-driven)

### Task 1: `visibleRows` + `BrowserRow`/`PluginTypeFilter` in `:data`

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/plugin/repo/PluginCatalogFilter.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/plugin/repo/PluginCatalogFilterTest.kt`

`BrowserRow` currently lives in `RepoBrowserViewModel` (app). It moves to `:data` so the pure filter function can use it without app dependencies. The installed side is modeled in the filter as a generic `InstalledEntry` (source OR preset), so `visibleRows` stays testable without plugin-host types.

- [ ] **Step 1: write a failing test**

```kotlin
package com.komgareader.data.plugin.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginCatalogFilterTest {

    private fun installed(name: String, kind: PluginKind) =
        InstalledEntry(packageName = "pkg.$name", displayName = name, kind = kind)

    private fun discovered(name: String, kind: PluginKind, desc: String = "") =
        BrowserRow(
            item = BrowsableEntry(
                entry = RepoPluginEntry(packageName = "pkg.$name", name = name, description = desc),
                repoName = "Repo",
                repoUrl = "https://x/repo.json",
                kind = kind,
            ),
            state = InstallState.NOT_INSTALLED,
            compatible = true,
        )

    @Test
    fun `empty filters keep everything, installed and discovered split`() {
        val out = visibleRows(
            installed = listOf(installed("Kavita", PluginKind.SOURCE)),
            discovered = listOf(discovered("Comick", PluginKind.SOURCE)),
            query = "",
            typeFilter = PluginTypeFilter.ALL,
        )
        assertEquals(listOf("Kavita"), out.installed.map { it.displayName })
        assertEquals(listOf("Comick"), out.discovered.map { it.item.entry.name })
    }

    @Test
    fun `type filter SOURCES drops presets from both sections`() {
        val out = visibleRows(
            installed = listOf(installed("Kavita", PluginKind.SOURCE), installed("Sepia", PluginKind.PRESET)),
            discovered = listOf(discovered("Comick", PluginKind.SOURCE), discovered("Warm", PluginKind.PRESET)),
            query = "",
            typeFilter = PluginTypeFilter.SOURCES,
        )
        assertEquals(listOf("Kavita"), out.installed.map { it.displayName })
        assertEquals(listOf("Comick"), out.discovered.map { it.item.entry.name })
    }

    @Test
    fun `query matches name and description, case-insensitive, both sections`() {
        val out = visibleRows(
            installed = listOf(installed("Kavita", PluginKind.SOURCE), installed("Comick", PluginKind.SOURCE)),
            discovered = listOf(discovered("Warm", PluginKind.PRESET, desc = "kavita preset")),
            query = "kav",
            typeFilter = PluginTypeFilter.ALL,
        )
        assertEquals(listOf("Kavita"), out.installed.map { it.displayName })
        assertEquals(listOf("Warm"), out.discovered.map { it.item.entry.name })
    }

    @Test
    fun `showDivider only when both sections non-empty after filtering`() {
        val both = visibleRows(
            installed = listOf(installed("Kavita", PluginKind.SOURCE)),
            discovered = listOf(discovered("Comick", PluginKind.SOURCE)),
            query = "", typeFilter = PluginTypeFilter.ALL,
        )
        assertTrue(both.showDivider)

        val onlyInstalled = visibleRows(
            installed = listOf(installed("Kavita", PluginKind.SOURCE)),
            discovered = emptyList(),
            query = "", typeFilter = PluginTypeFilter.ALL,
        )
        assertEquals(false, onlyInstalled.showDivider)

        val onlyDiscovered = visibleRows(
            installed = emptyList(),
            discovered = listOf(discovered("Comick", PluginKind.SOURCE)),
            query = "", typeFilter = PluginTypeFilter.ALL,
        )
        assertEquals(false, onlyDiscovered.showDivider)
    }
}
```

- [ ] **Step 2: Run the test (red)**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.PluginCatalogFilterTest"`
Expected: FAIL — `visibleRows`/`InstalledEntry`/`PluginTypeFilter`/`VisibleRows` unresolved.

- [ ] **Step 3: Minimale Implementierung**

```kotlin
package com.komgareader.data.plugin.repo

/** Type filter of the plugins tab (chip "All/Sources/Presets"). */
enum class PluginTypeFilter { ALL, SOURCES, PRESETS }

/** Source-agnostic view of an installed plugin APK (source OR preset). */
data class InstalledEntry(
    val packageName: String,
    val displayName: String,
    val kind: PluginKind,
)

/** Result of the filtering: both sections + whether a divider belongs between them. */
data class VisibleRows(
    val installed: List<InstalledEntry>,
    val discovered: List<BrowserRow>,
    val showDivider: Boolean,
)

private fun PluginKind.matches(filter: PluginTypeFilter): Boolean = when (filter) {
    PluginTypeFilter.ALL -> true
    PluginTypeFilter.SOURCES -> this == PluginKind.SOURCE
    PluginTypeFilter.PRESETS -> this == PluginKind.PRESET
}

/**
 * Pure filtering of the plugins tab: apply type chip + search text to installed AND discovered.
 * Installed stay on top; the divider only appears when after filtering BOTH sections have content
 * have (no floating line above an empty area).
 */
fun visibleRows(
    installed: List<InstalledEntry>,
    discovered: List<BrowserRow>,
    query: String,
    typeFilter: PluginTypeFilter,
): VisibleRows {
    val q = query.trim()
    val inst = installed.filter {
        it.kind.matches(typeFilter) && (q.isBlank() || it.displayName.contains(q, ignoreCase = true))
    }
    val disc = discovered.filter {
        it.item.kind.matches(typeFilter) && (
            q.isBlank() ||
                it.item.entry.name.contains(q, ignoreCase = true) ||
                it.item.entry.description.contains(q, ignoreCase = true)
        )
    }
    return VisibleRows(inst, disc, showDivider = inst.isNotEmpty() && disc.isNotEmpty())
}
```

Also move `BrowserRow` from `RepoBrowserViewModel.kt` here (same package `com.komgareader.data.plugin.repo`):

```kotlin
/** A browser row: merged entry + derived install state + ABI compatibility. */
data class BrowserRow(
    val item: BrowsableEntry,
    val state: InstallState,
    val compatible: Boolean,
)
```

- [ ] **Step 4: Test green**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.PluginCatalogFilterTest"`
Expected: PASS (4 Tests).

- [ ] **Step 5: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/repo/PluginCatalogFilter.kt data/src/test/kotlin/com/komgareader/data/plugin/repo/PluginCatalogFilterTest.kt
git commit -m "feat(data): pure visibleRows-Filter + BrowserRow after :data pull"
```

---

## Phase 1 — `PluginCatalog` (@Singleton, discovery state)

### Task 2: `PluginCatalog` create (local scan + prune + repo fetch + install)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt`

Consolidates the I/O from `PluginsViewModel.refresh()` (scan + prune) and `RepoBrowserViewModel` (fetch + install). Holds state as StateFlows observed by the thin VM. **No** ViewModel lifecycle binding — the `SyncCoordinator` (app start) and the VM (reload) drive the same instance.

- [ ] **Step 1: Write file**

```kotlin
package com.komgareader.app.data

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import com.komgareader.app.ui.plugins.PluginInstaller
import com.komgareader.app.ui.plugins.InstallResult
import com.komgareader.app.ui.plugins.planPluginPrune
import com.komgareader.data.plugin.repo.BrowsableEntry
import com.komgareader.data.plugin.repo.BrowserRow
import com.komgareader.data.plugin.repo.InstalledEntry
import com.komgareader.data.plugin.repo.PluginKind
import com.komgareader.data.plugin.repo.PluginRepoClient
import com.komgareader.data.plugin.repo.RepoStore
import com.komgareader.data.plugin.repo.installState
import com.komgareader.data.plugin.repo.mergeRepoEntries
import com.komgareader.data.plugin.repo.parseRepoIndex
import com.komgareader.data.plugin.repo.pluginKindOf
import com.komgareader.data.plugin.repo.resolveApkUrl
import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.CollectionRepository
import com.komgareader.domain.repository.ColorProfileRepository
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.plugin.PluginAbi
import com.komgareader.plugin.host.DiscoveredPlugin
import com.komgareader.plugin.host.DiscoveredPresetPlugin
import com.komgareader.plugin.host.PluginHost
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sole holder of the plugin discovery state (installed APK sources/presets + discovered
 * repo entries). From [SyncCoordinator] (app start/reload) and the thin `PluginsViewModel`
 * (reader) shared. Local scan = no network; repo fetch = network (only app start 1× + manual reload).
 */
@Singleton
class PluginCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pluginHost: PluginHost,
    private val servers: ServerRepository,
    private val registration: SourceRegistration,
    private val collections: CollectionRepository,
    private val colorProfiles: ColorProfileRepository,
    private val repoStore: RepoStore,
    private val client: PluginRepoClient,
    private val installer: PluginInstaller,
) {
    private val _sources = MutableStateFlow<List<DiscoveredPlugin>>(emptyList())
    val sources: StateFlow<List<DiscoveredPlugin>> = _sources.asStateFlow()

    private val _presetPlugins = MutableStateFlow<List<DiscoveredPresetPlugin>>(emptyList())
    val presetPlugins: StateFlow<List<DiscoveredPresetPlugin>> = _presetPlugins.asStateFlow()

    private val _discovered = MutableStateFlow<List<BrowserRow>>(emptyList())
    val discovered: StateFlow<List<BrowserRow>> = _discovered.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun dismissError() { _error.value = null }

     /** Installed as source-agnostic [InstalledEntry] (for the pure `visibleRows` filtering). */
    fun installedEntries(): List<InstalledEntry> =
        _sources.value.map { InstalledEntry(it.packageName, it.metadata.displayName, PluginKind.SOURCE) } +
            _presetPlugins.value.map { InstalledEntry(it.packageName, it.displayName, PluginKind.PRESET) }

    /**
     * Local APK scan (no network): re-discover sources + presets, then prune orphaned ones
     * (uninstalled APKs → delete profiles/plugin sources). Moved from PluginsViewModel.refresh().
     */
    suspend fun scanLocal() {
        val srcs = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverPlugins() }.getOrDefault(emptyList())
        }
        val presets = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverColorPresetPlugins() }.getOrDefault(emptyList())
        }
        _sources.value = srcs
        _presetPlugins.value = presets

        val installed = (srcs.map { it.packageName } + presets.map { it.packageName }).toSet()
        val taggedPkgs = colorProfiles.observeAll().first().mapNotNull { it.pluginPackage }
        val pluginConfigs = servers.configs.first().filter { it.kind == SourceKind.PLUGIN }
        val plan = planPluginPrune(installed, taggedPkgs, pluginConfigs)
        plan.presetPackagesToDrop.forEach { colorProfiles.deleteByPluginPackage(it) }
        plan.sourceConfigIdsToRemove.forEach { id ->
            val cfg = pluginConfigs.firstOrNull { it.id == id }
            servers.remove(id)
            cfg?.let { registration.sourceIdOf(it) }?.let { collections.removeSource(it) }
        }
    }

    /** Network repo fetch: load active repos, merge, compute install state. */
    suspend fun fetchRepos() {
        _loading.value = true
        val sources = repoStore.observeActive().first()
        val collected = mutableListOf<BrowsableEntry>()
        for (src in sources) {
            val body = client.fetchIndex(src.url) ?: continue
            val index = parseRepoIndex(body) ?: continue
            if (!src.official) repoStore.rememberName(src.url, index.name)
            val repoLabel = index.name.ifBlank { src.name }
            index.plugins.forEach {
                collected += BrowsableEntry(it, repoLabel, src.url, pluginKindOf(it.type))
            }
        }
        val merged = mergeRepoEntries(collected)
        _discovered.value = withContext(Dispatchers.IO) { merged.map { it.toRow() } }
        _loading.value = false
    }

    private fun BrowsableEntry.toRow(): BrowserRow {
        val installedVersion = runCatching {
            PackageInfoCompat.getLongVersionCode(
                context.packageManager.getPackageInfo(entry.packageName, 0),
            )
        }.getOrNull()
        val compatible = entry.abiVersion in PluginAbi.MIN_SUPPORTED..PluginAbi.VERSION
        return BrowserRow(this, installState(entry.versionCode, installedVersion), compatible)
    }

     /** Loads the APK, verifies the fingerprint, starts the installation (OS dialog). */
    suspend fun install(row: BrowserRow) {
        _error.value = null
        val url = resolveApkUrl(row.item.repoUrl, row.item.entry.apkUrl)
        val dir = File(context.cacheDir, "plugin-repo").apply { mkdirs() }
        val dest = File(dir, "${row.item.entry.packageName}-${row.item.entry.versionCode}.apk")
        val ok = client.download(url, dest)
        if (!ok) { _error.value = "download"; return }
        when (installer.verifyAndInstall(dest, row.item.entry.fingerprint)) {
            is InstallResult.FingerprintMismatch -> _error.value = "fingerprint"
            is InstallResult.Failed -> _error.value = "install"
            is InstallResult.SessionStarted -> Unit // OS dialog; re-scan on onResume
        }
    }

    suspend fun addRepo(url: String) { repoStore.addUserRepo(url); fetchRepos() }
    suspend fun removeRepo(id: Long) { repoStore.removeUserRepo(id); fetchRepos() }
    suspend fun setOfficialEnabled(enabled: Boolean) { repoStore.setOfficialEnabled(enabled); fetchRepos() }
}
```

> Note: `PluginInstaller`, `InstallResult`, `planPluginPrune` currently live in the package
> `com.komgareader.app.ui.plugins(.repo)`. Check the imports above and adjust them to the real package paths
> (`PluginInstaller`/`InstallResult` currently `com.komgareader.app.ui.plugins.repo`). When moving the
> catalog, do not change the package path of the installer types — only import them correctly.

- [ ] **Step 2: Build (catalog compiles, not yet used)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (possibly "unused" warnings; set the import paths of `PluginInstaller`/`InstallResult`/`planPluginPrune` exactly).

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt
git commit -m "feat(app): PluginCatalog @Singleton — shared discovery state (scan/fetch/install/prune)"
```

---

## Phase 2 — `SyncCoordinator` (@Singleton, sync seam)

### Task 3: `SyncCoordinator` with app-start latch + gating (test-driven on latch/gating)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/data/SyncCoordinator.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/data/SyncCoordinatorTest.kt`

The coordinator is the **one** place for sync decisions. event rein (`onAppStart`,
`onServerChanged`, `onManualReload`, `onCollectionsTabEntered`), Action inside. Testable against fakes:
`CollectionSyncManager` is `open`/interface-free → we inject narrow function lambdas instead,
so the coordinator stays purely testable (same pattern as `CollectionSyncManager`s lambda constructor).

- [ ] **Step 1: write a failing test**

```kotlin
package com.komgareader.app.data

import com.komgareader.domain.usecase.VanishedCollection
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncCoordinatorTest {

    private class Spy {
        var fullSyncCount = 0
        var pullOnlyCount = 0
        var scanLocalCount = 0
        var fetchReposCount = 0
    }

    private fun coordinator(spy: Spy, displayMode: String) = SyncCoordinator(
        fullSync = { spy.fullSyncCount++; emptyList() },
        pullOnlySync = { spy.pullOnlyCount++ },
        scanLocal = { spy.scanLocalCount++ },
        fetchRepos = { spy.fetchReposCount++ },
        displayMode = { displayMode },
    )

    @Test
    fun `onAppStart runs once even if called twice`() = runTest {
        val spy = Spy()
        val c = coordinator(spy, "LCD")
        c.onAppStart()
        c.onAppStart()
        assertEquals(1, spy.fullSyncCount)
        assertEquals(1, spy.scanLocalCount)
        assertEquals(1, spy.fetchReposCount)
    }

    @Test
    fun `onAppStart on EINK still runs full sync once (app-start is allowed)`() = runTest {
        val spy = Spy()
        coordinator(spy, "EINK").onAppStart()
        assertEquals(1, spy.fullSyncCount)
    }

    @Test
    fun `onServerChanged pulls only`() = runTest {
        val spy = Spy()
        coordinator(spy, "EINK").onServerChanged()
        assertEquals(1, spy.pullOnlyCount)
        assertEquals(0, spy.fullSyncCount)
    }

    @Test
    fun `onManualReload fetches repos and rescans local`() = runTest {
        val spy = Spy()
        coordinator(spy, "EINK").onManualReload()
        assertEquals(1, spy.fetchReposCount)
        assertEquals(1, spy.scanLocalCount)
    }

    @Test
    fun `onCollectionsTabEntered full-syncs on LCD but not on EINK`() = runTest {
        val lcd = Spy(); coordinator(lcd, "LCD").onCollectionsTabEntered(); assertEquals(1, lcd.fullSyncCount)
        val eink = Spy(); coordinator(eink, "EINK").onCollectionsTabEntered(); assertEquals(0, eink.fullSyncCount)
    }
}
```

- [ ] **Step 2: Run the test (red)**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.data.SyncCoordinatorTest"`
Expected: FAIL — `SyncCoordinator` unresolved.

- [ ] **Step 3: `SyncCoordinator` implement**

```kotlin
package com.komgareader.app.data

import com.komgareader.app.ui.collections.aggressiveSyncAllowed
import com.komgareader.domain.repository.SettingsRepository
import com.komgareader.domain.usecase.VanishedCollection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * THE one place for sync/discovery decisions. Call sites only report the event
 * (app start, server changed, manual reload, collections tab entered); WHAT syncs/is discovered then,
 * is decided exclusively by this class. Source-agnostic — delegates to CollectionSyncManager
 * (collections) and PluginCatalog (plugins). Books/libs load reactively via the existing
 * ActiveSource flows (LibraryViewModel); the app-start sync triggers their collections/plugin part.
 *
 * App loads once per launch (battery-friendly on E-ink): [onAppStart] is latch-protected.
 */
@Singleton
class SyncCoordinator(
    private val fullSync: suspend () -> List<VanishedCollection>,
    private val pullOnlySync: suspend () -> Unit,
    private val scanLocal: suspend () -> Unit,
    private val fetchRepos: suspend () -> Unit,
    private val displayMode: suspend () -> String,
) {
    @Inject constructor(
        sync: CollectionSyncManager,
        catalog: PluginCatalog,
        settings: SettingsRepository,
    ) : this(
        fullSync = { sync.fullSync() },
        pullOnlySync = { sync.pullOnlySync() },
        scanLocal = { catalog.scanLocal() },
        fetchRepos = { catalog.fetchRepos() },
        displayMode = { settings.displayMode.first() },
    )

    private val mutex = Mutex()
    private var appStartDone = false

     /** Once per app launch: collections full sync + local plugin scan + 1× repo fetch. Best-effort per domain. */
    suspend fun onAppStart() {
        mutex.withLock {
            if (appStartDone) return
            appStartDone = true
        }
        runCatching { fullSync() }
        runCatching { scanLocal() }
        runCatching { fetchRepos() }
    }

     /** Server added/updated/removed → only pull its collections. */
    suspend fun onServerChanged() { runCatching { pullOnlySync() } }

    /** Reload button in the plugins tab: fetch repo again + rescan locally. */
    suspend fun onManualReload() {
        runCatching { fetchRepos() }
        runCatching { scanLocal() }
    }

     /** Collections tab entered: on non-E-ink additionally fully synchronize (battery gating). */
    suspend fun onCollectionsTabEntered() {
        if (aggressiveSyncAllowed(displayMode())) runCatching { fullSync() }
    }
}
```

- [ ] **Step 4: Test green**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.data.SyncCoordinatorTest"`
Expected: PASS (5 Tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/SyncCoordinator.kt app/src/test/kotlin/com/komgareader/app/data/SyncCoordinatorTest.kt
git commit -m "feat(app): SyncCoordinator — central sync seam (app start latch + Gating), test-driven"
```

---

## Phase 3 — Thin `PluginsViewModel`

### Task 4: Switch `PluginsViewModel` to `PluginCatalog` + `SyncCoordinator`

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt`

The VM now only holds UI state (query, type filter) + delegates discovery to the catalog and reload to
the coordinator. Add/import/remove actions stay (server add now calls `coordinator.onServerChanged`).

- [ ] **Step 1: Replace file**

```kotlin
package com.komgareader.app.ui.plugins

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.komgareader.app.data.PluginCatalog
import com.komgareader.app.data.SyncCoordinator
import com.komgareader.data.plugin.repo.BrowserRow
import com.komgareader.data.plugin.repo.PluginTypeFilter
import com.komgareader.data.plugin.repo.VisibleRows
import com.komgareader.data.plugin.repo.visibleRows
import com.komgareader.domain.model.ColorProfile
import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.ColorProfileRepository
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.plugin.ColorPresetSpec
import com.komgareader.plugin.host.DiscoveredPlugin
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.komgareader.data.plugin.repo.ColorPresetImporter
import javax.inject.Inject

@HiltViewModel
class PluginsViewModel @Inject constructor(
    private val catalog: PluginCatalog,
    private val coordinator: SyncCoordinator,
    private val servers: ServerRepository,
    private val colorProfiles: ColorProfileRepository,
) : ViewModel() {

    val sources = catalog.sources
    val presetPlugins = catalog.presetPlugins
    val loading = catalog.loading
    val error = catalog.error

    val profiles: StateFlow<List<ColorProfile>> =
        colorProfiles.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    fun setQuery(q: String) { _query.value = q }

    private val _typeFilter = MutableStateFlow(PluginTypeFilter.ALL)
    val typeFilter: StateFlow<PluginTypeFilter> = _typeFilter.asStateFlow()
    fun setTypeFilter(f: PluginTypeFilter) { _typeFilter.value = f }

    /** Filtered, display-ready view: installed on top, discovered below, divider flag. */
    val visible: StateFlow<VisibleRows> =
        combine(catalog.sources, catalog.presetPlugins, catalog.discovered, _query, _typeFilter) { _, _, disc, q, f ->
            visibleRows(catalog.installedEntries(), disc, q, f)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VisibleRows(emptyList(), emptyList(), false))

    /** Local re-scan on tab `onResume` (no network) — detects install/uninstall + prunes. */
    fun rescanLocal() = viewModelScope.launch { catalog.scanLocal() }.let {}

     /** Reload button: network repo fetch + local scan via the coordinator. */
    fun reload() = viewModelScope.launch { coordinator.onManualReload() }.let {}

    fun install(row: BrowserRow) = viewModelScope.launch { catalog.install(row) }.let {}
    fun dismissError() { catalog.dismissError() }

    fun addRepo(url: String) = viewModelScope.launch { catalog.addRepo(url) }.let {}
    fun removeRepo(id: Long) = viewModelScope.launch { catalog.removeRepo(id) }.let {}
    fun setOfficialEnabled(enabled: Boolean) = viewModelScope.launch { catalog.setOfficialEnabled(enabled) }.let {}

     /** Persist confirmed plugin source (kind = PLUGIN, TOFU pin in extras) + trigger sync. */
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
        coordinator.onServerChanged()
    }.let {}

    fun importPreset(pkg: String, spec: ColorPresetSpec) = viewModelScope.launch {
        val profile = ColorPresetImporter.toProfileOrNull(spec) ?: return@launch
        colorProfiles.upsert(profile.copy(pluginPackage = pkg))
    }.let {}

    fun removeImportedProfile(profile: ColorProfile) = viewModelScope.launch {
        colorProfiles.delete(profile.id)
    }.let {}
}
```

> `repos` for the repo-mgmt modal still comes directly: add
> `val repos = repoStore.observeActive()...` if the modal needs it — see Task 5; there
> `RepoStore` is additionally injected if needed OR the catalog exposes `repos`. **Decision:**
> `PluginCatalog` exposes `val repos: StateFlow<List<RepoSource>>` (add in Task 2:
> `repoStore.observeActive()` is a Flow — do NOT hold it as a StateFlow in the catalog, but give it to the VM
> `repoStore`-free via `catalog` methods; for the modal a `repos` flow is enough). Concretely: in Task 2
> give `val reposFlow = repoStore.observeActive()` as a `Flow` out of the catalog and in the VM
> `val repos = catalog.reposFlow.stateIn(...)`.

- [ ] **Step 2: Check `ColorPresetImporter` import path**

Run: `grep -rn "object ColorPresetImporter\|class ColorPresetImporter" data/ app/`
Expected: one hit — adjust the import path above exactly (today `com.komgareader.data.plugin.ColorPresetImporter`).

- [ ] **Step 3: Build (PluginsScreen/HomeScreen not yet adapted → expected errors only there)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: FAIL only in `PluginsScreen.kt`/`HomeScreen.kt` (old VM API). The VM itself compiles. (Turns green in Task 5/6.)

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt
git commit -m "refactor(app): thin PluginsViewModel — catalog/coordinator delegate, query+type filter"
```

---

## Phase 4 — Vereinte `PluginsScreen`

### Task 5: `PluginsScreen` as a single list (installed / divider / discovered) + repo management modal

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt`

Content-only (TopBar supplied by HomeScreen). List = installed rows (top), `HorizontalDivider` only when
`visible.showDivider`, then discovered rows. The screen reads search/filter state from the VM. The
repo-mgmt modal + error dialog move here from `RepoBrowserScreen`. The "Open repo browser" button is removed.

- [ ] **Step 1: Replace `PluginsScreen`** (core; keep `PluginRow`/`PresetImportRow` unchanged, take over `RepoRow`/`RepoManagementModal` from RepoBrowserScreen)

```kotlin
@Composable
fun PluginsScreen(
    modifier: Modifier = Modifier,
    showRepoManagement: Boolean = false,
    onRepoManagementDismiss: () -> Unit = {},
    viewModel: PluginsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val visible by viewModel.visible.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val sources by viewModel.sources.collectAsState()
    val presets by viewModel.presetPlugins.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val repos by viewModel.repos.collectAsState()
    val error by viewModel.error.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.rescanLocal()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var tofuFor by remember { mutableStateOf<DiscoveredPlugin?>(null) }
    var configFor by remember { mutableStateOf<DiscoveredPlugin?>(null) }
    var presetDetailFor by remember { mutableStateOf<DiscoveredPresetPlugin?>(null) }

    fun uninstall(pkg: String) {
        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
    }

    // Fast lookup from InstalledEntry back to the Discovered-Plugin (for ⚙ actions).
    fun sourceFor(pkg: String): DiscoveredPlugin? = sources.firstOrNull { it.packageName == pkg }
    fun presetFor(pkg: String): DiscoveredPresetPlugin? = presets.firstOrNull { it.packageName == pkg }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (visible.installed.isEmpty() && visible.discovered.isEmpty() && !loading) {
            Text(
                s.pluginTabEmpty,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Installed (above)
        visible.installed.forEach { item ->
            when (item.kind) {
                PluginKind.SOURCE -> sourceFor(item.packageName)?.let { src ->
                    PluginRow(
                        title = src.metadata.displayName,
                        typeLabel = s.pluginTabSourceLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = src.abiVersion,
                        configureLabel = s.pluginConfigure,
                        uninstallLabel = s.pluginUninstall,
                        onConfigure = { tofuFor = src },
                        onUninstall = { uninstall(src.packageName) },
                    )
                }
                PluginKind.PRESET -> presetFor(item.packageName)?.let { p ->
                    PluginRow(
                        title = p.displayName,
                        typeLabel = s.pluginTabPresetLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = p.abiVersion,
                        configureLabel = s.pluginConfigure,
                        uninstallLabel = s.pluginUninstall,
                        onConfigure = { presetDetailFor = p },
                        onUninstall = { uninstall(p.packageName) },
                    )
                }
            }
        }
        if (visible.showDivider) {
            HorizontalDivider(thickness = EinkTokens.hairline, color = MaterialTheme.colorScheme.outlineVariant)
        }
        if (loading) LoadingIndicator()
        // discovered (below)
        visible.discovered.forEach { row ->
            RepoRow(row = row, onInstall = { viewModel.install(row) })
        }
    }

    if (showRepoManagement) {
        RepoManagementModal(
            repos = repos,
            onDismiss = onRepoManagementDismiss,
            onAdd = viewModel::addRepo,
            onRemove = viewModel::removeRepo,
            onToggleOfficial = viewModel::setOfficialEnabled,
        )
    }

    error?.let { code ->
        val msg = when (code) {
            "fingerprint" -> s.repoBrowserErrorFingerprint
            "download" -> s.repoBrowserErrorDownload
            else -> s.repoBrowserErrorInstall
        }
        EinkInfoDialog(title = s.repoBrowserErrorTitle, onDismiss = { viewModel.dismissError() }, closeLabel = s.close) {
            Text(msg, style = MaterialTheme.typography.bodyMedium)
        }
    }

    tofuFor?.let { plugin ->
        PluginTofuModal(plugin = plugin, onDismiss = { tofuFor = null }, onConfirm = { tofuFor = null; configFor = plugin })
    }
    configFor?.let { plugin ->
        PluginConfigModal(plugin = plugin, onDismiss = { configFor = null }, onSubmit = { values -> viewModel.addPluginSource(plugin, values); configFor = null })
    }
    presetDetailFor?.let { p ->
        EinkInfoDialog(title = s.pluginPresetsTitle, onDismiss = { presetDetailFor = null }, closeLabel = s.close) {
            p.presets.forEach { spec ->
                PresetImportRow(
                    spec = spec,
                    imported = profiles.any { it.pluginPackage == p.packageName && it.name == spec.name },
                    importLabel = s.pluginPresetImport,
                    removeLabel = s.pluginPresetRemove,
                    importedLabel = s.pluginPresetImported,
                    onImport = { viewModel.importPreset(p.packageName, spec) },
                    onRemove = {
                        profiles.firstOrNull { it.pluginPackage == p.packageName && it.name == spec.name }
                            ?.let { viewModel.removeImportedProfile(it) }
                    },
                )
            }
        }
    }
}
```

- [ ] **Step 2: Copy `RepoRow` + `RepoManagementModal` from `RepoBrowserScreen.kt` to `PluginsScreen.kt`** (private composables, verbatim from the read lines 124–227; add `import`s `HorizontalDivider`, `LoadingIndicator`, `EinkToggle`, `PluginKind`, `RepoSource`, `InstallState`, `OutlinedTextField`). Do NOT take over the "Open repo browser" `EinkOutlinedButton`.

- [ ] **Step 3: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: FAIL only in `HomeScreen.kt` (call `PluginsScreen(onOpenRepoBrowser=…)` + reload/settings actions). PluginsScreen compiles.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt
git commit -m "feat(app): one plugins page — installed on top, divider, discovered below + repo mgmt/install inline"
```

---

## Phase 5 — HomeScreen TopBar (TAB_PLUGINS)

### Task 6: Type filter chip + ⚙ repo settings + ⟳ reload in the plugins tab

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt`

In the Plugins tab, the central search carries its text into the `PluginsViewModel`; the type chip sits in the
`leading` slot (like the library chips); on the right are ⚙ (opens repo-mgmt modal via a state) and ⟳ (reload).

- [ ] **Step 1: Add VM + states** (up with the other VMs, ~line 100–106)

```kotlin
    val pluginsVm: com.komgareader.app.ui.plugins.PluginsViewModel = hiltViewModel()
    val pluginTypeFilter by pluginsVm.typeFilter.collectAsState()
    var showRepoMgmt by remember { mutableStateOf(false) }
```

- [ ] **Step 2: Couple search to plugins** — in the `EinkSearchBar` block: for TAB_PLUGINS pass `query` live to the VM. In `onQueryChange` add:

```kotlin
                                onQueryChange = {
                                    query = it
                                    if (selected == TAB_PLUGINS) pluginsVm.setQuery(it)
                                },
```

and `onClear` add: `if (selected == TAB_PLUGINS) pluginsVm.setQuery("")`. Extend placeholder:
`placeholder = if (onSettingsTab) s.searchSettingsHint else if (selected == TAB_PLUGINS) s.pluginSearchHint else s.searchMediaHint`.

- [ ] **Step 3: Type chip in the `leading` slot** — extend the `leading` condition so that for TAB_PLUGINS a segment chip appears. Simplest E-ink-compliant variant: three `TypeFilterChip`-like buttons via `AnchoredMenuPopup` OR a compact `SegmentedChoiceRow`. **Decision (YAGNI, consistent with library chip):** a single chip that rotates through the three values (tap = next filter), label = current filter:

```kotlin
                                leading = if (selected == TAB_PLUGINS) {
                                    {
                                        PluginFilterChip(
                                            label = when (pluginTypeFilter) {
                                                PluginTypeFilter.ALL -> s.pluginFilterAll
                                                PluginTypeFilter.SOURCES -> s.pluginFilterSources
                                                PluginTypeFilter.PRESETS -> s.pluginFilterPresets
                                            },
                                            onClick = {
                                                pluginsVm.setTypeFilter(
                                                    when (pluginTypeFilter) {
                                                        PluginTypeFilter.ALL -> PluginTypeFilter.SOURCES
                                                        PluginTypeFilter.SOURCES -> PluginTypeFilter.PRESETS
                                                        PluginTypeFilter.PRESETS -> PluginTypeFilter.ALL
                                                    },
                                                )
                                            },
                                        )
                                    }
                                } else if (selected == TAB_LIBRARY && (typeFilter.value.isNotEmpty() || downloadedOnly)) {
                                     { /* existing library chips, unchanged */ }
                                } else null,
```

`PluginFilterChip` as small privates Composable at the bottom of HomeScreen.kt create it (flat, 1.5px border,
`LocalDesignTokens.accent` behind `allowsAccentColor`, no animation) — analogous to `TypeFilterChip` (line 318+),
but `onClick` instead of `onRemove` and without a ✕ icon.

- [ ] **Step 4: Action icons on the right** — in the `when (selected)` block (line 194) add:

```kotlin
                                TAB_PLUGINS -> {
                                    IconButton(onClick = { showRepoMgmt = true }) {
                                        Icon(AppIcons.Settings, contentDescription = s.repoBrowserManage)
                                    }
                                    IconButton(onClick = { pluginsVm.reload() }) {
                                        Icon(AppIcons.Refresh, contentDescription = s.repoBrowserRefresh)
                                    }
                                }
```

- [ ] **Step 5: Screen-Aufruf adapt** (Z. 291):

```kotlin
                        TAB_PLUGINS -> PluginsScreen(
                            showRepoManagement = showRepoMgmt,
                            onRepoManagementDismiss = { showRepoMgmt = false },
                            viewModel = pluginsVm,
                        )
```

- [ ] **Step 6: `onSelect` reset** (line 299) add: `showRepoMgmt = false` and `pluginsVm.setQuery("")`.

- [ ] **Step 7: Add imports**: `com.komgareader.data.plugin.repo.PluginTypeFilter`. `PluginsScreen` is already imported (line 59).

- [ ] **Step 8: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: FAIL only in `MainActivity.kt` (`onOpenRepoBrowser` gone). HomeScreen compiles.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt
git commit -m "feat(app): Plugins tab top bar — type filter chip + repo settings + reload"
```

---

## Phase 6 — Wiring: MainActivity + delegierende VMs

### Task 7: Remove route `plugin-repos`, call `onAppStart`

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt`

- [ ] **Step 1: Inject `SyncCoordinator`** (with the other `@Inject lateinit var`, ~line 51–62):

```kotlin
    @Inject lateinit var syncCoordinator: com.komgareader.app.data.SyncCoordinator
```

- [ ] **Step 2: Trigger app-start sync** — in the `setContent` block, inside `KomgaReaderTheme { … }` right after `val nav = rememberNavController()` (line 121):

```kotlin
                    androidx.compose.runtime.LaunchedEffect(Unit) { syncCoordinator.onAppStart() }
```

- [ ] **Step 3: `HomeScreen` call** (lines 133–137): **remove** the `onOpenRepoBrowser = …` line.

- [ ] **Step 4: Remove route** (lines 243–245): **delete** the `composable("plugin-repos") { … }` block and remove the import `import com.komgareader.app.ui.plugins.repo.RepoBrowserScreen` (line 33).

- [ ] **Step 5: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (RepoBrowser files still exist, just no longer referenced).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/MainActivity.kt
git commit -m "feat(app): SyncCoordinator.onAppStart at app start; plugin-repos route removed"
```

### Task 8: CollectionsViewModel + SettingsViewModel delegate to the coordinator

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt`

- [ ] **Step 1: CollectionsViewModel** — inject `SyncCoordinator`, delegate the app-start/tab triggers. `syncOnceOnEnter()` now does NOT call `coordinator.onCollectionsTabEntered()` (that would be gated); instead the first entry remains a full sync. **Concretely:** extend the constructor with `private val coordinator: com.komgareader.app.data.SyncCoordinator`; replace `syncOnTabOpen()` with `viewModelScope.launch { coordinator.onCollectionsTabEntered() }`. `syncOnceOnEnter()`/`runFullSync()`/`syncNow()` stay (they call `sync.fullSync()` directly — manual/first full sync is tab-owned behavior and yields `vanished` for the modal, which the coordinator does not pass through). No behavior change, only `syncOnTabOpen` moves the gating from the VM into the coordinator.

```kotlin
    // Tab open: gating decision now lives in the coordinator (centralized).
    fun syncOnTabOpen() = viewModelScope.launch { coordinator.onCollectionsTabEntered() }
```

> Note: `onCollectionsTabEntered` discards the `vanished` result (gated background sync).
> That is acceptable — `vanished` is captured on first entry (`syncOnceOnEnter` → `runFullSync`) and on
> `syncNow()`. The `aggressiveSyncAllowed` import in the VM can be removed if no longer used.

- [ ] **Step 2: SettingsViewModel** — inject `SyncCoordinator`; in `saveServer()` replace `runCatching { sync.pullOnlySync() }` with `coordinator.onServerChanged()`. If `sync: CollectionSyncManager` becomes unused, remove the injection. `removeServer()`: after the local cleanup, additionally `coordinator.onServerChanged()` is NOT needed (removal does not pull) — leave unchanged.

```kotlin
        coordinator.onServerChanged()
```

- [ ] **Step 3: Build + existing tests**

Run: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL; all existing unit tests green.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsViewModel.kt app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt
git commit -m "refactor(app): collections/settings sync triggers via SyncCoordinator"
```

---

## Phase 7 — Remove dead repo-browser files

### Task 9: Delete `RepoBrowserScreen` + `RepoBrowserViewModel`

**Files:**
- Delete: `app/src/main/kotlin/com/komgareader/app/ui/plugins/repo/RepoBrowserScreen.kt`
- Delete: `app/src/main/kotlin/com/komgareader/app/ui/plugins/repo/RepoBrowserViewModel.kt`

- [ ] **Step 1: Make sure `BrowserRow` has already been moved to `:data`** (Task 1) — otherwise the build breaks.

Run: `grep -rn "class RepoBrowserViewModel\|fun RepoBrowserScreen\|data class BrowserRow" app/`
Expected: `BrowserRow` no longer in `app/` (only in `:data`); the two RepoBrowser symbols before deletion only in the files to be deleted.

- [ ] **Step 2: Delete + build**

```bash
git rm app/src/main/kotlin/com/komgareader/app/ui/plugins/repo/RepoBrowserScreen.kt app/src/main/kotlin/com/komgareader/app/ui/plugins/repo/RepoBrowserViewModel.kt
./gradlew :app:compileDebugKotlin
```
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git commit -m "chore(app): remove dead repo browser screen/VM (merged into plugins tab)"
```

---

## Phase 8 — i18n-Strings

### Task 10: New strings (filter chips, plugin search) DE + EN

**Files:**
- Modify: (i18n sources) (`grep -rln "pluginTabEmpty" app/src/main` → the `Strings` interface + DE/EN impl files)

- [ ] **Step 1: Add keys in the `Strings` interface**

```kotlin
    val pluginSearchHint: String
    val pluginFilterAll: String
    val pluginFilterSources: String
    val pluginFilterPresets: String
```

- [ ] **Step 2: DE values** — `pluginSearchHint = "Search plugins"`, `pluginFilterAll = "All"`, `pluginFilterSources = "Sources"`, `pluginFilterPresets = "Presets"`.

- [ ] **Step 3: EN values** — `pluginSearchHint = "Search plugins"`, `pluginFilterAll = "All"`, `pluginFilterSources = "Sources"`, `pluginFilterPresets = "Presets"`.

- [ ] **Step 4: Build (compile-time DE/EN parity)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL — if a key is missing in one language, the compiler fails.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/
git commit -m "feat(i18n): plugin search + type filter labels (DE+EN)"
```

---

## Phase 9 — update docs + E2E (docs-match-code)

### Task 11: Update skill + rule + memory to the SyncCoordinator

**Files:**
- Modify: `.claude/skills/komga-collection-server-sync/SKILL.md` (confirm path via `find .claude -name SKILL.md -path '*collection*'`)
- Modify: `.claude/rules/architecture-seams.md`
- Modify: `/home/gabriel/.claude/projects/-home-gabriel-Documents-Projekte-komga-reader/memory/` (sync-relevant memo + MEMORY.md line)

- [ ] **Step 1: `komga-collection-server-sync` skill** — describe the scattered entry points (`syncOnceOnEnter`/`syncOnTabOpen`, server connect→`pullOnlySync`, plugin add→`pullOnlySync`) as "now call `SyncCoordinator`"; document the coordinator as the sync seam (event→action contracts `onAppStart`/`onServerChanged`/`onManualReload`/`onCollectionsTabEntered`, app-start latch, gating in it). `CollectionSyncManager` remains the collections executor under the coordinator.

- [ ] **Step 2: `architecture-seams.md`** — add a short current-state paragraph: "SyncCoordinator (app/data, 2026-06-11) bundles the sync/discovery triggers; PluginCatalog holds the shared discovery state; the repo browser has been merged into the Plugins tab."

- [ ] **Step 3: Memory** — update the existing sync/plugin memo or create a new `sync-coordinator.md` + MEMORY.md line.

- [ ] **Step 4: Commit**

```bash
git add .claude docs
git commit -m "docs: SyncCoordinator + unified plugins page (docs-match-code)"
```

### Task 12: E2E on emulator (`eink_test`)

**Precondition:** emulator `eink_test` (1264×1680@300) running; local test Komga + Docker Kavita reachable
([[local-test-komga]], [[local-test-kavita]]).

- [ ] **Step 1: Installieren**

```bash
./gradlew :app:installDebug
```

- [ ] **Step 2: Verify manually/screenshot** (or extend the existing E2E test):
  1. Start app → open Plugins tab: installed plugins (Kavita/preset) on top; with repo hits present, divider + discovered below; without installed, NO divider.
  2. Type in the search bar at the top → filters installed + discovered.
  3. Cycle the type chip (All→Sources→Presets) → list filters; divider disappears when a section becomes empty.
  4. ⚙ → repo-mgmt modal (toggle official repo, add/remove URL).
  5. ⟳ → repo reload, discovered entries updated.
  6. Install from "discovered" → OS dialog → on return the entry moves to "installed" (onResume rescan).
  7. The "Discover plugins" button no longer exists; there is no separate page.

- [ ] **Step 3: Build-Gesamtlauf**

Run: `./gradlew :app:compileDebugKotlin :data:testDebugUnitTest :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all unit tests green.

- [ ] **Step 4: Commit (if E2E test code was added)**

```bash
git add app/src/androidTest
git commit -m "test(app): E2E unified plugins page (filter/divider/reload/install)"
```

---

## Self-review notes (checked before handoff)

- **Spec coverage:** A SyncCoordinator (Task 3, 7, 8) · B one page + route/button gone (Task 5, 6, 7, 9) ·
  C VM merge + `visibleRows` (Task 1, 4) · type chip + divider-only-when-both (Task 1, 5, 6) ·
  live fetch 1× at start + reload (Task 2, 3) · docs/skill (Task 11). Complete.
- **Type consistency:** `BrowserRow`/`PluginKind`/`InstallState` in `:data`; `visibleRows`/`VisibleRows`/
  `InstalledEntry`/`PluginTypeFilter` named consistently; `PluginCatalog`-methods
  `scanLocal`/`fetchRepos`/`install`/`installedEntries` match VM + Koordinator-Lambdas.
- **Open verification during the build:** exact import paths of `PluginInstaller`/`InstallResult`/
  `planPluginPrune`/`ColorPresetImporter` (Task 2/4 steps check this via `grep`); `PluginCatalog.repos` flow
  for the modal (Task 4 note).
