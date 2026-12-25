package com.inkleaf.domain.model

/** Granularity of a collection. SERIES → Komga /collections, BOOK → Komga /readlists. */
enum class CollectionKind { SERIES, BOOK }

/** Sync status of a collection relative to ONE source. */
enum class SyncStatus { SYNCED, DIRTY, LOCAL_ONLY, UNSUPPORTED, FORBIDDEN }

/** A member: one work (series or book) of a specific source. */
data class CollectionMember(
    val sourceId: Long,
    val remoteId: String,
    val title: String,
)

/**
 * Canonical, cross-source collection. Identity across sources = [name].
 * [members] is ordered; the app keeps the canonical order.
 */
data class UserCollection(
    val id: Long,
    val name: String,
    val kind: CollectionKind,
    val members: List<CollectionMember>,
)
