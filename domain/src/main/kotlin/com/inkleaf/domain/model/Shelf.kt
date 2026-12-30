package com.inkleaf.domain.model

/**
 * User-defined app library. Bundles selected containers per source
 * (Komga libraries). [defaultContentType] is the optional viewer fallback
 * when a series' metadata does not indicate a reading direction (see ResolveViewerType).
 */
data class Shelf(
    val id: Long,
    val name: String,
    val sources: List<ShelfSource>,
    val defaultContentType: ContentType? = null,
)

/** Auswahl innerhalb einer Quelle. [containerIds] leer = ganze Quelle. */
data class ShelfSource(
    val sourceId: Long,
    val containerIds: List<String> = emptyList(),
)
