package com.inkleaf.domain.repository

import com.inkleaf.domain.model.ContentType

/**
 * Persists manual content-type assignments per work (series), cross-source
 * via [sourceId] + [seriesRemoteId]. The manual type only applies when no library
 * prescribes a type — the library default has priority (see ResolveViewerType fallback).
 */
interface SeriesOverrideRepository {
    /** Manually set type of this work, or `null` if none is set. */
    suspend fun get(sourceId: Long, seriesRemoteId: String): ContentType?

    /** All manual types of a source as `seriesRemoteId → type` (for list/filter resolution). */
    suspend fun all(sourceId: Long): Map<String, ContentType>

    /** Sets ([type] != null) or deletes ([type] == null) the manual type. */
    suspend fun set(sourceId: Long, seriesRemoteId: String, type: ContentType?)
}
