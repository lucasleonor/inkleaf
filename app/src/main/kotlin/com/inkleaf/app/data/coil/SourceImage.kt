package com.inkleaf.app.data.coil

/** Coil-Model for a sources-loaded Picture. pageNumber is 1-based. */
data class SourceImage(
    val sourceId: Long,
    override val bookRemoteId: String,
    val pageNumber: Int,
) : ReaderPageImage {
    override val pageKey: Int get() = pageNumber
}
