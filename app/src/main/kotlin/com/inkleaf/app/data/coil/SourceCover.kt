package com.inkleaf.app.data.coil

/**
 * Coil-Model for a sources-loaded **Cover** (Cover). [isSeries] distinguishes
 * Series- from Book-/Chapter-Cover; [remoteId] is the sources-internal Series- or Book-ID.
 */
data class SourceCover(val sourceId: Long, val remoteId: String, val isSeries: Boolean)
