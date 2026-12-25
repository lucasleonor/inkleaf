package com.inkleaf.domain.source

import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.RemoteCollection

/**
 * Optional capability (seam A): source can write user collections server-side.
 * Sources without a write path (OPDS, stub) do **not** implement this → the UI keeps their
 * members purely local. [kind] selects the endpoint family in the impl (Komga: collections vs
 * readlists). Membership is set via full list (replace semantics).
 */
interface CollectionSyncSource : MediaSource {
    /** Can this session really write? (Komga: ADMIN role). If false, read/local only. */
    suspend fun canWriteCollections(): Boolean
    suspend fun listCollections(kind: CollectionKind): List<RemoteCollection>
    suspend fun createCollection(kind: CollectionKind, name: String, memberRemoteIds: List<String>): RemoteCollection
    suspend fun updateCollection(kind: CollectionKind, remoteId: String, name: String, memberRemoteIds: List<String>)
    suspend fun deleteCollection(kind: CollectionKind, remoteId: String)
}
