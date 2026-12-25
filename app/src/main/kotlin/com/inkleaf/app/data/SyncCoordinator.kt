package com.inkleaf.app.data

import com.inkleaf.data.external.ExternalBookOpener
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.usecase.VanishedCollection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one place for the Sync-/Discovery-Decisions. Call-Sites report only the Event
 * (App-Start, Server changed, manual Reload, Collections-Tab enter); WHAT then syncs/discovered,
 * decides exclusively this Class. Sources-agnostic  -  delegated to CollectionSyncManager
 * (Collections) and PluginCatalog (Plugins). Works/Libs load reactive over the existing
 * ActiveSource-Flows (LibraryViewModel); the App-Start-Sync encounters whose Collection/Plugin part.
 *
 * App loads one-time per Launch (battery-saving on E-Ink): [onAppStart] is latch-protected.
 */
@Singleton
class SyncCoordinator(
    private val fullSync: suspend () -> List<VanishedCollection>,
    private val pullOnlySync: suspend () -> Unit,
    private val scanLocal: suspend () -> Unit,
    private val fetchRepos: suspend () -> Unit,
    private val syncLocalDownloads: suspend () -> Unit,
    private val purgeExternal: suspend () -> Unit,
    private val displayMode: suspend () -> String,
    /** Caches collection-member covers (Seam A) so the collage/grid show them offline. Fire-and-forget. */
    private val prewarmCovers: suspend () -> Unit = {},
) {
    @Inject constructor(
        sync: CollectionSyncManager,
        catalog: PluginCatalog,
        localDownloads: LocalDownloadSync,
        externalOpener: ExternalBookOpener,
        settings: SettingsRepository,
        collectionCovers: CollectionCoverPrewarmer,
    ) : this(
        fullSync = { sync.fullSync() },
        pullOnlySync = { sync.pullOnlySync() },
        scanLocal = { catalog.scanLocal() },
        fetchRepos = { catalog.fetchRepos() },
        syncLocalDownloads = { localDownloads.sync() },
        purgeExternal = { externalOpener.purgeTransient() },
        displayMode = { settings.displayMode.first() },
        prewarmCovers = { collectionCovers.prewarm() },
    )

    private val appStartMutex = Mutex()
    private var appStartDone = false

    /** One-time per App-Launch: Collection-Full-Sync + local Plugin-Scan + 1× Repo-Fetch. Best-effort je Domain. */
    suspend fun onAppStart() {
        appStartMutex.withLock {
            if (appStartDone) return
            appStartDone = true
        }
        runCatching { fullSync() }
        runCatching { scanLocal() }
        runCatching { fetchRepos() }
        runCatching { syncLocalDownloads() }
        runCatching { purgeExternal() }
        runCatching { prewarmCovers() }
    }

    /** Server added/updates/removed (also local Folder) → Collections pullen + local Downloads reflect. */
    suspend fun onServerChanged() {
        runCatching { pullOnlySync() }
        runCatching { syncLocalDownloads() }
        runCatching { prewarmCovers() }
    }

    /** Reload-Button in Plugins-Tab: Repo new fetch + local new scan + local Downloads reflect. */
    suspend fun onManualReload() {
        runCatching { fetchRepos() }
        runCatching { scanLocal() }
        runCatching { syncLocalDownloads() }
    }

    /**
     * Plugins-Tab becomes visible (onResume): only local new scan (no Network). Catches Install/
     * Uninstall via the over the OS-Dialog passed  -  the local Scan prunt uninstalled
     * Sources/Profile and pulls the Install-States the Discovery-List after. NO Repo-Fetch
     * (battery-saving; the Network-Index changes itself at Uninstall not).
     */
    suspend fun onPluginsTabResumed() { runCatching { scanLocal() } }

    /** Collections-Tab enter: on Not-E-Ink additional full synchronize (Battery-Gating). */
    suspend fun onCollectionsTabEntered() {
        if (aggressiveSyncAllowed(displayMode())) {
            runCatching { fullSync() }
            runCatching { prewarmCovers() }
        }
    }
}
