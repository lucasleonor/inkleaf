package com.inkleaf.app.data

import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.SyncStatus
import com.inkleaf.domain.model.UserCollection
import com.inkleaf.domain.repository.CollectionRepository
import com.inkleaf.domain.repository.CollectionSyncLink
import com.inkleaf.domain.source.CollectionSyncSource
import com.inkleaf.domain.usecase.SyncPlan
import com.inkleaf.domain.usecase.VanishedCollection
import com.inkleaf.domain.usecase.groupBySource
import com.inkleaf.domain.usecase.mergeSubsets
import com.inkleaf.domain.usecase.planCollectionSync
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrated the server-agnostic Part-Sync a Collection: per Source the Subset
 * (Replace-Semantics) upserts, Status per Source in the Repository-Link write. Holds
 * NO HTTP-Details (the lie in Sources-Impl); Sources-Resolution over [resolver]
 * (in Prod = ActiveSource::collectionSource).
 */
@Singleton
class CollectionSyncManager(
    private val repo: CollectionRepository,
    private val resolver: suspend (sourceId: Long) -> CollectionSyncSource?,
    private val allSources: suspend () -> List<Pair<Long, CollectionSyncSource>>,
    /** Provides the real Display to (sourceId, kind, remoteId) or null (→ Fallback remoteId).
     *  SERIES via BrowsableSource.seriesDetail; BOOK still not (Follow-up). */
    private val titleResolver: suspend (sourceId: Long, kind: CollectionKind, remoteId: String) -> String?,
) {
    @Inject constructor(repo: CollectionRepository, active: ActiveSource) : this(
        repo,
        { id -> active.collectionSource(id) },
        { active.allCollectionSources() },
        { sourceId, kind, remoteId -> resolveMemberTitle(active, sourceId, kind, remoteId) },
    )

    private val syncMutex = Mutex()

    /** Real Title the Work or Fallback on the remoteId (the simultaneously the Sync-Link remains). */
    private suspend fun resolveTitle(sourceId: Long, kind: CollectionKind, remoteId: String): String =
        titleResolver(sourceId, kind, remoteId)?.takeIf { it.isNotBlank() } ?: remoteId

    /** Pushes the canonical Collection in all affected Sources (best-effort, per Source). */
    suspend fun push(collection: UserCollection) {
        val perSource = groupBySource(collection.members)
        for ((sourceId, members) in perSource) {
            val source = resolver(sourceId)
            if (source == null) {
                writeLink(collection.id, sourceId, null, SyncStatus.UNSUPPORTED, dirty = true)
                continue
            }
            if (!source.canWriteCollections()) {
                writeLink(collection.id, sourceId, null, SyncStatus.FORBIDDEN, dirty = true)
                continue
            }
            val remoteIds = members.map { it.remoteId }
            val result = runCatching {
                val adopt = source.listCollections(collection.kind).firstOrNull { it.name == collection.name }
                if (adopt != null) {
                    source.updateCollection(collection.kind, adopt.remoteId, collection.name, remoteIds)
                    adopt.remoteId
                } else {
                    source.createCollection(collection.kind, collection.name, remoteIds).remoteId
                }
            }
            result.fold(
                onSuccess = { remoteId -> writeLink(collection.id, sourceId, remoteId, SyncStatus.SYNCED, dirty = false) },
                onFailure = { writeLink(collection.id, sourceId, null, SyncStatus.FORBIDDEN, dirty = true) },
            )
        }
    }

    /**
     * Full bidirectional Sync (Start/Tab/Button): push + pull + Discovery + vanished.
     * There a server disappeared (earlier synchrone) Collections back  -  the UI confirmed whose
     * local Deletion. Discovery + Pull run muted.
     */
    suspend fun fullSync(): List<VanishedCollection> = runSync(allowPush = true, collectVanished = true)

    /**
     * Server-Connect-Sync: ONLY pullen (Discovery + Server-gains-Overwrite). Pushes NOT and
     * reports NO vanished  -  at Connecting a Servers are whose Collections merely
     * in the App pulled, local Collections are never on the (frisch connected) Server pressed.
     */
    suspend fun pullOnlySync() {
        runSync(allowPush = false, collectVanished = false)
    }

    private suspend fun runSync(allowPush: Boolean, collectVanished: Boolean): List<VanishedCollection> =
        syncMutex.withLock {
            val collections = repo.collections.first()
            val links = collections.associate { it.id to repo.syncLinks(it.id).first() }
            val srcs = allSources()

            val vanished = mutableListOf<VanishedCollection>()
            for (kind in CollectionKind.values()) {
                val kindCollections = collections.filter { it.kind == kind }
                // A UNREACHABLE Source (offline / Listen-Error) becomes OMITTED, not as empty
                // used: otherwise reports planCollectionSync all their earlier synchronous Collections as
                // "vanished" (wrong "Server has deleted", only because no Connection). Only a
                // reachable Source, the really `[]` provides, counts as real Empty. planCollectionSync
                // skips Sources, the not in the Map are (`remotePerSource[sourceId] ?: continue`).
                val remotePerSource = srcs.mapNotNull { (id, src) ->
                    runCatching { src.listCollections(kind) }.getOrNull()?.let { id to it }
                }.toMap()
                val plan = planCollectionSync(
                    local = kindCollections,
                    links = links.filterKeys { id -> kindCollections.any { it.id == id } },
                    remotePerSource = remotePerSource,
                    kind = kind,
                )
                executePlan(plan, kind, allowPush = allowPush)
                if (collectVanished) vanished += plan.vanished
            }

            // Title-Healing: Legacy-Members, whose Title still the remoteId is (before the
            // Title-Resolution discovered), real Title reload  -  without the Sync-Link to change.
            val current = repo.collections.first()
            for (c in current) {
                if (c.members.none { it.title == it.remoteId }) continue
                val healed = c.members.map { m ->
                    if (m.title == m.remoteId) m.copy(title = resolveTitle(m.sourceId, c.kind, m.remoteId)) else m
                }
                if (healed != c.members) repo.updateMemberTitles(c.id, healed)
            }

            vanished.distinctBy { it.collectionId }
        }

    private suspend fun executePlan(plan: SyncPlan, kind: CollectionKind, allowPush: Boolean) {
        // 1) Discovery: Server-Collection local create. Komgas listCollections provides only Member-IDs,
        //    no Title  -  the real Display je Member over the Source resolve (Fallback: remoteId).
        for (d in plan.createLocal) {
            val newId = repo.create(d.remote.name, d.kind)
            val members = d.remote.memberRemoteIds.map { rid ->
                CollectionMember(d.sourceId, rid, resolveTitle(d.sourceId, d.kind, rid))
            }
            repo.setMembers(newId, members)   // marked Link DIRTY/remoteId=null …
            writeLink(newId, d.sourceId, d.remote.remoteId, SyncStatus.SYNCED, dirty = false, updatedAt = d.remote.updatedAt)
        }
        // 2) Pull-Overwrite: Server-Subset gains for this Source. mergeSubsets.titleFor are NOT
        //    suspend → Title upfront resolve (existing local Title gains, otherwise over the Source,
        //    otherwise remoteId).
        for (p in plan.pullOverwrite) {
            val current = repo.get(p.collectionId) ?: continue
            val titles = p.serverMemberRemoteIds.associateWith { rid ->
                current.members.firstOrNull { it.sourceId == p.sourceId && it.remoteId == rid }?.title
                    ?: resolveTitle(p.sourceId, kind, rid)
            }
            val merged = mergeSubsets(current.members, mapOf(p.sourceId to p.serverMemberRemoteIds)) { _, rid ->
                titles[rid] ?: rid
            }
            repo.setMembers(p.collectionId, merged)   // … nulls the Link → direct with Server-Stand correct:
            writeLink(p.collectionId, p.sourceId, p.remoteId, SyncStatus.SYNCED, dirty = false, updatedAt = p.serverUpdatedAt)
        }
        // 3) Push: local Stand to Server (only in bidirektionalen Sync  -  at pure Connect-Pull
        //    skipped). Hint: push() stamps the Link with the Devices-Clock; lies the Server-Clock
        //    minimal before, triggers the next fullSync exact A idempotent Pull out, the the Link on
        //    the Server-Timestamp anchors (itself-corrective, no Ping-Pong).
        if (allowPush) {
            for (id in plan.pushLocal) {
                repo.get(id)?.let { push(it) }
            }
        }
        // vanished: NOT automatic delete  -  the UI confirmed.
    }

    /** Deletes the Server-Collections in allen sync-capable Sources (best-effort). */
    suspend fun deleteEverywhere(collection: UserCollection) {
        for (sourceId in collection.members.map { it.sourceId }.toSet()) {
            val source = resolver(sourceId) ?: continue
            if (!source.canWriteCollections()) continue
            runCatching {
                source.listCollections(collection.kind).firstOrNull { it.name == collection.name }
                    ?.let { source.deleteCollection(collection.kind, it.remoteId) }
            }
        }
    }

    private suspend fun writeLink(
        collectionId: Long,
        sourceId: Long,
        remoteId: String?,
        status: SyncStatus,
        dirty: Boolean,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        repo.updateSyncLink(CollectionSyncLink(collectionId, sourceId, remoteId, status, dirty, updatedAt))
    }
}

/** Default-Title-Resolution over the agnostic Source: SERIES via [seriesDetail], otherwise null
 *  (BOOK are Follow-up). Top-level, so the delegating Constructor they without Instance-Access
 *  out a Lambda out call can. */
private suspend fun resolveMemberTitle(
    active: ActiveSource,
    sourceId: Long,
    kind: CollectionKind,
    remoteId: String,
): String? =
    if (kind == CollectionKind.SERIES) {
        runCatching { active.get(sourceId)?.seriesDetail(remoteId)?.title }.getOrNull()
    } else {
        null
    }
