package com.inkleaf.app.ui.collections

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.CollectionSyncManager
import com.inkleaf.app.data.SyncCoordinator
import com.inkleaf.app.ui.common.holdSpinning
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.UserCollection
import com.inkleaf.domain.repository.CollectionRepository
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.usecase.VanishedCollection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.inkleaf.domain.model.SyncStatus
import javax.inject.Inject

@HiltViewModel
class CollectionsViewModel @Inject constructor(
    private val repo: CollectionRepository,
    private val sync: CollectionSyncManager,
    private val settings: SettingsRepository,
    private val coordinator: SyncCoordinator,
    private val active: ActiveSource,
    private val downloads: DownloadRepository,
) : ViewModel() {

    val collections: StateFlow<List<UserCollection>> =
        repo.collections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Display the Collections-Tabs (List/Tile/big Tile), persisted. Default LARGE_TILE. */
    val viewMode: StateFlow<String> =
        settings.collectionsViewMode.stateIn(viewModelScope, SharingStarted.Eagerly, "LARGE_TILE")

    fun setViewMode(mode: String) = viewModelScope.launch { settings.setCollectionsViewMode(mode) }

    private val _vanished = MutableStateFlow<List<VanishedCollection>>(emptyList())
    val vanished: StateFlow<List<VanishedCollection>> = _vanished.asStateFlow()

    /** True while a full sync runs  -  drives the spinning sync button (list header + detail). */
    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private var autoSyncedOnce = false

    /** One-time Auto-Sync at first Becoming (Recompositions resolve no Storm out). */
    fun syncOnceOnEnter() {
        if (autoSyncedOnce) return
        autoSyncedOnce = true
        runFullSync()
    }

    /** Tab-Open: Gating-Decision lies now in Coordinator (centralized). */
    fun syncOnTabOpen() = viewModelScope.launch { coordinator.onCollectionsTabEntered() }

    private fun runFullSync() = viewModelScope.launch { runSync() }

    private suspend fun runSync() = _syncing.holdSpinning {
        _vanished.value = sync.fullSync()
    }

    /** "Here also delete": local remove (Server-State remains  -  Collection is gone there). */
    fun confirmVanishedDelete(ids: List<Long>) = viewModelScope.launch {
        ids.forEach { repo.delete(it) }
        _vanished.value = emptyList()
    }

    /** "Here keep": Modal close; Collection remains, next Push places it on the server again. */
    fun dismissVanished() { _vanished.value = emptyList() }

    /**
     * Provides for each Collection-ID, whether they "only local" are  -  i.e. at a Sync-Link
     * has Status LOCAL_ONLY, UNSUPPORTED or FORBIDDEN. Becomes in Overview-Screen as Badge displayed.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val localOnly: StateFlow<Map<Long, Boolean>> = repo.collections
        .flatMapLatest { cols ->
            if (cols.isEmpty()) return@flatMapLatest flowOf(emptyMap())
            val linkFlows = cols.map { col ->
                repo.syncLinks(col.id).map { links ->
                    col.id to links.any { it.status in problemStatuses }
                }
            }
            combine(linkFlows) { pairs -> pairs.toMap() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun create(name: String, kind: CollectionKind) = viewModelScope.launch {
        repo.create(name, kind)
    }

    fun rename(id: Long, name: String) = viewModelScope.launch { repo.rename(id, name) }

    fun delete(id: Long, serverToo: Boolean) = viewModelScope.launch {
        if (serverToo) repo.get(id)?.let { sync.deleteEverywhere(it) }
        repo.delete(id)
    }

    fun addMember(id: Long, member: CollectionMember) = viewModelScope.launch {
        repo.addMember(id, member)
        repo.get(id)?.let { sync.push(it) }
    }

    /**
     * Several Works in **a** Coroutine sequential add  -  `addMember` is read-modify-write,
     * parallel `launch`-Calls would itself mutually overwrite (only the last would). A
     * concluding Push.
     */
    fun addMembers(id: Long, members: List<CollectionMember>) = viewModelScope.launch {
        members.forEach { repo.addMember(id, it) }
        repo.get(id)?.let { sync.push(it) }
    }

    fun removeMember(id: Long, sourceId: Long, remoteId: String) = viewModelScope.launch {
        repo.removeMember(id, sourceId, remoteId)
        repo.get(id)?.let { sync.push(it) }
    }

    // User-initiated "now synchronize" = full bidirectional Sync (push + pull)
    // over all Collections/Sources. No Argument: fullSync covers anyway the whole Library.
    fun syncNow() = viewModelScope.launch { runSync() }

    /** All Sync-Links a Collection, as Flow  -  for the Explanation-Dialog. */
    fun syncLinks(collectionId: Long) = repo.syncLinks(collectionId)

    // --- Offline-Availability the Members (Collection-Detail) ---

    /** Reachability je Source the just opened Collection; `null` = still not tried. */
    private val _onlineSources = MutableStateFlow<Set<Long>?>(null)

    /**
     * Tests je distinct Member-Source ONCE the Reachability (a easier Cover-Fetch, short
     * Timeout)  -  sources-agnostic over [ActiveSource], gilt for Komga/OPDS/Plugin same. The Result
     * controls the Offline-Filter in [membersFor]: a unreachable Source shows only their local
     * downloaded Members.
     */
    fun probeCollectionSources(collectionId: Long) = viewModelScope.launch {
        val col = repo.get(collectionId) ?: return@launch
        val online = col.members.map { it.sourceId }.distinct().filter { sourceId ->
            val source = active.get(sourceId) ?: return@filter false
            val probe = col.members.first { it.sourceId == sourceId }
            runCatching {
                withTimeoutOrNull(REACH_TIMEOUT_MS) {
                    source.coverBytes(probe.remoteId, isSeriesCover = col.kind == CollectionKind.SERIES)
                } != null
            }.getOrDefault(false)
        }.toSet()
        _onlineSources.value = online
    }

    /**
     * Visible Members a Collection after the Offline-Filter. Until the Reachability-Probe lands
     * (`_onlineSources == null`) is [CollectionMembersUi.loading] true  -  the Screen shows a
     * Loading-Display, no Member appears short and disappears again. After accesses the Filter;
     * [CollectionMembersUi.emptyOffline] becomes only after the Probe true.
     */
    fun membersFor(collectionId: Long): Flow<CollectionMembersUi> =
        combine(repo.collections, downloads.downloads, _onlineSources) { cols, dls, online ->
            val col = cols.find { it.id == collectionId }
                ?: return@combine CollectionMembersUi(emptyList(), emptyOffline = false)
            if (online == null) return@combine CollectionMembersUi(emptyList(), emptyOffline = false, loading = true)
            val visible = visibleMembers(col.members, downloadedMemberKeys(dls, col.kind), online)
            CollectionMembersUi(
                members = visible,
                emptyOffline = visible.isEmpty() && col.members.isNotEmpty(),
            )
        }

    companion object {
        private val problemStatuses = setOf(SyncStatus.LOCAL_ONLY, SyncStatus.UNSUPPORTED, SyncStatus.FORBIDDEN)

        /** Short Timeout je Sources-Reachability-Probe  -  offline fast fails, not depend. */
        private const val REACH_TIMEOUT_MS = 4_000L
    }
}
