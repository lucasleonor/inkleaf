package com.inkleaf.domain.model

/**
 * A series from a source. [contentTypeOverride] allows overriding the type
 * given by the shelf, per series.
 *
 * [summary], [status] and [genres] are generic, source-agnostic
 * metadata (seam A): every `MediaSource` (module `source-api`) fills them,
 * as far as the backend provides them — otherwise they stay empty/`null`.
 */
data class Series(
    val id: Long,
    val sourceId: Long,
    val remoteId: String,
    val title: String,
    val coverUrl: String? = null,
    val contentTypeOverride: ContentType? = null,
    val summary: String? = null,
    val status: String? = null,
    val genres: List<String> = emptyList(),
    val readingDirection: ReadingDirection? = null,
    /** Container (Komga library) the series belongs to; for path-independent shelf assignment. */
    val libraryId: String? = null,
)
