package com.inkleaf.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.domain.model.LibraryEntry
import com.inkleaf.domain.model.LibrarySortOrder
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.repository.LibraryRepository
import com.inkleaf.domain.repository.ReadProgressRepository
import com.inkleaf.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject


/** One row of the curated library tab. */
@ConsistentCopyVisibility
data class CuratedLibraryItem private constructor(
    val sourceId: Long,
    val seriesRemoteId: String,
    val title: String,
    /** Epoch millis of the series' most recent read progress, null = never read. */
    val lastReadAt: Long?,
    /** When the series was added to the curated library (epoch millis, from the DB entry). */
    val addedAt: Long,
    /** Fully resolved series (cover, summary, status, genres, ...) from the source; null when [available] is false. */
    val series: Series?,
) {
    val available: Boolean = series != null

    constructor(entry: LibraryEntry, lastReadAt: Long?, series: Series?) :
            this(
                sourceId = entry.sourceId,
                seriesRemoteId = entry.seriesRemoteId,
                addedAt = entry.addedAt,
                title = series?.title?.ifBlank { null } ?: entry.title,
                lastReadAt = lastReadAt,
                series = series
            )
}

/**
 * ViewModel for the curated library home tab: only series the user explicitly added.
 * Joins [LibraryRepository] entries with read progress (sort + last-read) and resolves
 * each entry against its source via [ActiveSource] (Seam A — never a concrete source).
 * Entries whose source is gone keep their cached title and show as unavailable
 * (StubSource pattern).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CuratedLibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val settings: SettingsRepository,
    private val active: ActiveSource,
    private val readProgress: ReadProgressRepository,
) : ViewModel() {

    val sortOrder: StateFlow<LibrarySortOrder> = settings.librarySortOrder
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibrarySortOrder.LAST_READ)

    fun setSortOrder(order: LibrarySortOrder) {
        viewModelScope.launch { settings.setLibrarySortOrder(order) }
    }

    /** Tile zoom shared with the browse tab (same persisted setting). */
    val gridZoom: StateFlow<Float> = settings.libraryGridZoom
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1.0f)

    fun setGridZoom(zoom: Float) {
        viewModelScope.launch { settings.setLibraryGridZoom(zoom) }
    }

    val items: StateFlow<List<CuratedLibraryItem>> =
        combine(
            libraryRepository.entries(),
            sortOrder,
        ) { entries, order -> entries to order }
            .flatMapLatest { (entries, order) ->
                flow {
                    val resolved = entries.map { entry -> resolveEntry(entry) }
                    emit(sortCuratedLibraryItems(resolved, order))
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Resolves one library entry against its source. Best-effort: any failure (source
     * unreachable, series deleted on the server) falls back to the cached entry data with
     * [CuratedLibraryItem.available] = false.
     *
     * Last-read comes from the local read_progress rows (they carry seriesRemoteId) —
     * no `source.books()` call needed, and it works even when the source is gone.
     */
    private suspend fun resolveEntry(
        entry: LibraryEntry,
    ): CuratedLibraryItem {
        val lastReadAt = readProgress.findSeries(entry.sourceId, entry.seriesRemoteId)
            .maxOfOrNull { it.updatedAt }
        val detail = withContext(Dispatchers.IO) {
            runCatching { active.get(entry.sourceId)?.seriesDetail(entry.seriesRemoteId) }.getOrNull()
        }
        return CuratedLibraryItem(
            entry = entry,
            lastReadAt = lastReadAt,
            series = detail,
        )
    }
}
