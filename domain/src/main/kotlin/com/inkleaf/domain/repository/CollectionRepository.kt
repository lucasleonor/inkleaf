package com.inkleaf.domain.repository

import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.SyncStatus
import com.inkleaf.domain.model.UserCollection
import kotlinx.coroutines.flow.Flow

/** Per-source sync link of a collection (app-side truth about the sync state). */
data class CollectionSyncLink(
    val collectionId: Long,
    val sourceId: Long,
    val remoteCollectionId: String?,
    val status: SyncStatus,
    val dirty: Boolean,
    val updatedAt: Long,   // UTC epoch millis: local change time or last synced server state
)

interface CollectionRepository {
    val collections: Flow<List<UserCollection>>
    fun syncLinks(collectionId: Long): Flow<List<CollectionSyncLink>>

    suspend fun create(name: String, kind: CollectionKind): Long
    suspend fun rename(collectionId: Long, name: String)
    suspend fun delete(collectionId: Long)

    /** Sets the ordered member list (canonical) + marks affected sources dirty. */
    suspend fun setMembers(collectionId: Long, members: List<CollectionMember>)
    suspend fun addMember(collectionId: Long, member: CollectionMember)
    suspend fun removeMember(collectionId: Long, sourceId: Long, remoteId: String)

    /** Updates ONLY the display titles of the members — NO sync-link change, no dirty.
     *  For title healing (legacy data with title==remoteId). */
    suspend fun updateMemberTitles(collectionId: Long, members: List<CollectionMember>)

    /** Sync engine writes the result back. */
    suspend fun updateSyncLink(link: CollectionSyncLink)
    suspend fun get(collectionId: Long): UserCollection?

    /**
     * Removes all local collection data of a source (when logging off a server): members
     * and sync links of this [sourceId]. Collections that become completely empty AND were only
     * touched by this source are deleted entirely; collections with members of other sources remain.
     */
    suspend fun removeSource(sourceId: Long)
}
