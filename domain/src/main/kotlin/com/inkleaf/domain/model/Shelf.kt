package com.inkleaf.domain.model

/**
 * User-defined app library. Bundles selected containers per source
 * (Komga-Libraries). [defaultContentType] is the optional viewer fallback,
 * when series metadata does not provide a reading direction (see ResolveViewerType).
 */
data class Shelf(
    val id: Long,
    val name: String,
    val sources: List<ShelfSource>,
    val defaultContentType: ContentType? = null,
)

/** Selection within a source. [containerIds] empty = whole source. */
data class ShelfSource(
    val sourceId: Long,
    val containerIds: List<String> = emptyList(),
)
