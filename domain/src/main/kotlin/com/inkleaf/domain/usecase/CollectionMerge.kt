package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.SyncStatus

/** Group members by source, preserving order per source. */
fun groupBySource(members: List<CollectionMember>): Map<Long, List<CollectionMember>> =
    members.groupBy { it.sourceId }

/**
 * Merge: reconcile the canonical app list with the subsets reported by sync-capable sources.
 * - Members of a source that appears in the map are filtered to its reported remoteIds
 *   (entfernte verschwinden), in kanonischer Reihenfolge.
 * - New remoteIds of a source (in the map, but not canonical) are appended at the end.
 * - Members of sources that are NOT in the map (not sync-capable) remain untouched.
 */
fun mergeSubsets(
    canonical: List<CollectionMember>,
    perSourceRemoteIds: Map<Long, List<String>>,
    titleFor: (sourceId: Long, remoteId: String) -> String,
): List<CollectionMember> {
    val result = mutableListOf<CollectionMember>()
    val seen = mutableSetOf<Pair<Long, String>>()
    for (member in canonical) {
        val reported = perSourceRemoteIds[member.sourceId]
        if (reported == null) {
            result += member
            seen += member.sourceId to member.remoteId
        } else if (member.remoteId in reported) {
            result += member
            seen += member.sourceId to member.remoteId
        }
    }
    for ((sourceId, remoteIds) in perSourceRemoteIds) {
        for (remoteId in remoteIds) {
            if ((sourceId to remoteId) !in seen) {
                result += CollectionMember(sourceId, remoteId, titleFor(sourceId, remoteId))
                seen += sourceId to remoteId
            }
        }
    }
    return result
}

/** Derive the status per source from capability + dirty. */
fun deriveStatus(syncable: Boolean, canWrite: Boolean, dirty: Boolean): SyncStatus = when {
    !syncable -> SyncStatus.UNSUPPORTED
    !canWrite -> SyncStatus.FORBIDDEN
    dirty -> SyncStatus.DIRTY
    else -> SyncStatus.SYNCED
}
