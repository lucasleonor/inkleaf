package com.inkleaf.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.domain.model.LibraryEntry
import com.inkleaf.domain.model.LibrarySortOrder
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.repository.LibraryRepository
import com.inkleaf.domain.repository.LocalReadProgress
import com.inkleaf.domain.repository.ReadProgressRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.usecase.sortLibraryEntries
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One row of the curated library tab. */
data class CuratedLibraryItem(
    val sourceId: Long,
    val seriesRemoteId: String,
    val title: String,
    /** false when the source is gone/unreachable — the cached [title] is shown greyed out. */
    val available: Boolean,
    /** Epoch millis of the series' most recent read progress, null = never read. */
    val lastReadAt: Long?,
    /** Fully resolved series (cover, summary, status, genres, ...) from the source; null when [available] is false. */
    val series: Series?,
)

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

    val items: StateFlow<List<CuratedLibraryItem>> =
        combine(
            libraryRepository.entries(),
            readProgress.all,
            sortOrder,
        ) { entries, progress, order -> Triple(entries, progress, order) }
            .flatMapLatest { (entries, progress, order) ->
                flow {
                    val resolved = entries.map { entry -> entry to resolveEntry(entry, progress) }
                    val lastReadAt = resolved
                        .mapNotNull { (entry, item) -> item.lastReadAt?.let { entry.seriesRemoteId to it } }
                        .toMap()
                    val byKey = resolved.associate { (entry, item) -> (entry.sourceId to entry.seriesRemoteId) to item }
                    val sorted = sortLibraryEntries(entries, lastReadAt = lastReadAt, order = order)
                    emit(sorted.map { entry -> byKey.getValue(entry.sourceId to entry.seriesRemoteId) })
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Resolves one library entry against its source. Best-effort: any failure (source
     * unreachable, series deleted on the server) falls back to the cached entry data with
     * [CuratedLibraryItem.available] = false.
     */
    private suspend fun resolveEntry(
        entry: LibraryEntry,
        progress: Map<String, LocalReadProgress>,
    ): CuratedLibraryItem {
        val unavailable = CuratedLibraryItem(
            sourceId = entry.sourceId,
            seriesRemoteId = entry.seriesRemoteId,
            title = entry.title,
            available = false,
            lastReadAt = null,
            series = null,
        )
        val source = active.get(entry.sourceId) ?: return unavailable
        val detail = withContext(Dispatchers.IO) {
            runCatching { source.seriesDetail(entry.seriesRemoteId) }.getOrNull()
        } ?: return unavailable
        val books = withContext(Dispatchers.IO) {
            runCatching { source.books(entry.seriesRemoteId) }.getOrNull().orEmpty()
        }
        val lastReadAt = books.mapNotNull { progress[it.remoteId]?.updatedAt }.maxOrNull()
        return CuratedLibraryItem(
            sourceId = entry.sourceId,
            seriesRemoteId = entry.seriesRemoteId,
            title = detail.title.ifBlank { entry.title },
            available = true,
            lastReadAt = lastReadAt,
            series = detail,
        )
    }
}
