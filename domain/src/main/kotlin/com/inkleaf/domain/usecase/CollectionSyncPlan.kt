package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.RemoteCollection
import com.inkleaf.domain.model.UserCollection
import com.inkleaf.domain.repository.CollectionSyncLink

/** A collection discovered on the server but missing locally (discovery / pull). */
data class DiscoveredCollection(
    val sourceId: Long,
    val kind: CollectionKind,
    val remote: RemoteCollection,
)

/** Server wins for exactly this (collection, source): its subset overwrites locally. */
data class PullOverwrite(
    val collectionId: Long,
    val sourceId: Long,
    val serverMemberRemoteIds: List<String>,
    val remoteId: String,        // matched server remoteId → write back into the link
    val serverUpdatedAt: Long,   // server lastModified (UTC) → write into the link after the pull
)

/** Present locally, was already synced, now gone on the server → user confirmation needed. */
data class VanishedCollection(
    val collectionId: Long,
    val name: String,
)

data class SyncPlan(
    val createLocal: List<DiscoveredCollection>,
    val pushLocal: List<Long>,
    val pullOverwrite: List<PullOverwrite>,
    val vanished: List<VanishedCollection>,
)

/**
 * Pure sync planner (last-write-wins per UTC timestamp). Per (collection, source) link:
 *  - both present: server `updatedAt` > local `link.updatedAt` → pull, else push.
 *  - only server (no local match by remoteId/name): createLocal (discovery).
 *  - only local, never synced: push (create on the server).
 *  - only local, was synced, gone on the server: vanished.
 *
 * @param remotePerSource per source the server list of ONE kind family. The shell calls it
 *  separately per kind.
 * @param kind the kind family of the passed local and server lists; it is carried over into every
 *  [DiscoveredCollection], so the caller does not have to overwrite it when creating.
 */
fun planCollectionSync(
    local: List<UserCollection>,
    links: Map<Long, List<CollectionSyncLink>>,
    remotePerSource: Map<Long, List<RemoteCollection>>,
    kind: CollectionKind,
): SyncPlan {
    val createLocal = mutableListOf<DiscoveredCollection>()
    val pushLocal = mutableSetOf<Long>()
    val pullOverwrite = mutableListOf<PullOverwrite>()
    val vanished = mutableListOf<VanishedCollection>()

    // Records which server remoteIds per source were already assigned to a local match,
    // so they do not additionally appear as discovery candidates.
    val matchedRemoteIds = mutableMapOf<Long, MutableSet<String>>()

    for (collection in local) {
        val colLinks = links[collection.id].orEmpty()
        // All sources relevant for this collection (from members and existing links)
        val sourceIds = (collection.members.map { it.sourceId } + colLinks.map { it.sourceId }).toSet()
        for (sourceId in sourceIds) {
            val remotes = remotePerSource[sourceId] ?: continue
            val link = colLinks.firstOrNull { it.sourceId == sourceId }

            // Match first by known remoteId, otherwise by name (first connection without remoteId)
            val match = remotes.firstOrNull { it.remoteId == link?.remoteCollectionId }
                ?: remotes.firstOrNull { it.name == collection.name }

            if (match != null) {
                matchedRemoteIds.getOrPut(sourceId) { mutableSetOf() } += match.remoteId
                val localUpdated = link?.updatedAt ?: Long.MIN_VALUE
                if (match.updatedAt > localUpdated) {
                    // server is newer → pull
                    pullOverwrite += PullOverwrite(
                        collectionId = collection.id,
                        sourceId = sourceId,
                        serverMemberRemoteIds = match.memberRemoteIds,
                        remoteId = match.remoteId,
                        serverUpdatedAt = match.updatedAt,
                    )
                } else {
                    // Local is newer or equal (tie-break: local wins)
                    pushLocal += collection.id
                }
            } else {
                if (link?.remoteCollectionId != null) {
                    // was synced, gone on the server → user must decide
                    vanished += VanishedCollection(collection.id, collection.name)
                } else {
                    // Never created on the server yet → push now
                    pushLocal += collection.id
                }
            }
        }
    }

    // All server collections without a local match → create newly locally (discovery)
    for ((sourceId, remotes) in remotePerSource) {
        val matched = matchedRemoteIds[sourceId].orEmpty()
        for (remote in remotes) {
            if (remote.remoteId !in matched) {
                createLocal += DiscoveredCollection(sourceId, kind, remote)
            }
        }
    }

    return SyncPlan(
        createLocal = createLocal,
        pushLocal = pushLocal.toList(),
        pullOverwrite = pullOverwrite,
        vanished = vanished.distinctBy { it.collectionId },
    )
}
