package com.inkleaf.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.localSeries
import com.inkleaf.app.ui.common.holdSpinning
import com.inkleaf.app.ui.common.UiError
import com.inkleaf.app.ui.common.uiErrorOf
import com.inkleaf.data.download.DownloadManager
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.Shelf
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.SeriesOverrideRepository
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.ShelfRepository
import com.inkleaf.domain.usecase.ResolveShelfContentType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface LibraryUiState {
    data object NoServer : LibraryUiState
    data object Loading : LibraryUiState
    data class Content(
        val series: List<Series>,
        val serverConfig: ServerConfig?,
        val offline: Boolean = false,
        /** More Work-Type per Series (remoteId → Type)  -  same Value as the Type-Tag. */
        val effectiveTypes: Map<String, ContentType?> = emptyMap(),
    ) : LibraryUiState
    data class Error(val error: UiError) : LibraryUiState
}

/** Short Feedback to the UI (Snackbar-similar). */
sealed interface LibraryEvent {
    data class DownloadStarted(val count: Int) : LibraryEvent
    data object DownloadComplete : LibraryEvent
    data class DownloadError(val error: UiError) : LibraryEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val servers: ServerRepository,
    private val active: ActiveSource,
    private val downloadManager: DownloadManager,
    private val downloadRepository: DownloadRepository,
    private val shelfRepository: ShelfRepository,
    private val overrideRepository: SeriesOverrideRepository,
    private val coverPrewarmer: com.inkleaf.app.data.DownloadCoverPrewarmer,
) : ViewModel() {

    private val refreshTrigger = MutableStateFlow(0)
    private val resolveShelfContentType = ResolveShelfContentType()

    /**
     * More Work-Type per Series  -  **same rule as the Type-Tag** (Library-Default
     * has Priority before manual Assignment), so the Filter exact after the visible Tag
     * filters. See [com.inkleaf.app.ui.series.SeriesDetailViewModel].
     */
    private fun resolveTypes(
        series: List<Series>,
        shelves: List<Shelf>,
        overrides: Map<String, ContentType>,
    ): Map<String, ContentType?> =
        series.associate { item ->
            item.remoteId to (resolveShelfContentType(item, shelves) ?: overrides[item.remoteId])
        }

    /** Series with local Content → Download-Badge instead Cloud. */
    val localSeriesIds: StateFlow<Set<String>> = downloadRepository.downloads
        .map { list -> list.mapTo(mutableSetOf()) { it.seriesRemoteId } as Set<String> }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val state: StateFlow<LibraryUiState> =
        combine(servers.config, refreshTrigger, shelfRepository.shelves) { config, _, shelves ->
            config to shelves
        }
            .flatMapLatest { (config, shelves) ->
                flow {
                    emit(LibraryUiState.Loading)
                    // Multi-source: over ALL configured Sources (Seam A) aggregate  - 
                    // n Komga, OPDS, later Plugin-Server, mixed. Each Series carries their
                    // `sourceId`, so the Open the right Source meets.
                    val sources = active.all()
                    if (config == null || sources.isEmpty()) {
                        // Separate: nevertheless local Works show, otherwise "no Server".
                        val local = downloadRepository.downloads.first().localSeries()
                        emit(
                            if (local.isNotEmpty()) {
                                LibraryUiState.Content(
                                    local, config, offline = true,
                                    effectiveTypes = resolveTypes(local, shelves, emptyMap()),
                                )
                            } else {
                                LibraryUiState.NoServer
                            },
                        )
                        return@flow
                    }
                    val overrides = sources
                        .flatMap { runCatching { overrideRepository.all(it.id) }.getOrDefault(emptyMap()).entries }
                        .associate { it.key to it.value }
                    val results = sources.map { source ->
                        runCatching { browseAllSeries(source) }
                    }
                    emit(
                        if (results.any { it.isSuccess }) {
                            // Partial counts: Works aller reachable Sources show.
                            val series = results.mapNotNull { it.getOrNull() }.flatten()
                            LibraryUiState.Content(
                                series, config,
                                effectiveTypes = resolveTypes(series, shelves, overrides),
                            )
                        } else {
                            // No Source reachable → only local existing Works show.
                            val local = downloadRepository.downloads.first().localSeries()
                            if (local.isNotEmpty()) {
                                LibraryUiState.Content(
                                    local, config, offline = true,
                                    effectiveTypes = resolveTypes(local, shelves, overrides),
                                )
                            } else {
                                val error = results.firstNotNullOfOrNull { it.exceptionOrNull() }
                                LibraryUiState.Error(uiErrorOf(error))
                            }
                        },
                    )
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState.Loading)

    val events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 4)

    /** Spins the refresh button. A dedicated latch (not derived from [LibraryUiState.Loading])  -  a
     *  fast/offline refresh would conflate Loading away and the icon would never animate. */
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    fun refresh() {
        refreshTrigger.value++
        viewModelScope.launch { _refreshing.holdSpinning() }
    }

    fun downloadSeries(series: Series) {
        viewModelScope.launch {
            val source = active.get(series.sourceId) ?: return@launch
            runCatching {
                val books = withContext(Dispatchers.IO) { source.books(series.remoteId) }
                // Rich Series-Metadata ONCE load, so the Offline-Detail Description/
                // Status/Genres shows (the Server is offline not queryable).
                val detail = withContext(Dispatchers.IO) { runCatching { source.seriesDetail(series.remoteId) }.getOrNull() }
                events.emit(LibraryEvent.DownloadStarted(books.size))
                for (book in books) {
                    withContext(Dispatchers.IO) {
                        downloadManager.store(
                            bookRemoteId = book.remoteId,
                            sourceId = book.sourceId,
                            seriesRemoteId = series.remoteId,
                            title = book.title,
                            format = book.format.name,
                            totalPages = book.pageCount,
                            seriesTitle = series.title,
                            seriesCoverUrl = series.coverUrl,
                            number = book.number,
                            seriesSummary = detail?.summary ?: series.summary,
                            seriesStatus = detail?.status ?: series.status,
                            seriesGenres = detail?.genres ?: series.genres,
                        ) { out -> source.downloadTo(book.remoteId, out) }
                    }
                }
                events.emit(LibraryEvent.DownloadComplete)
                coverPrewarmer.prewarm()  // Cover offline fast instead on-demand-Render.
            }.onFailure { e ->
                events.emit(LibraryEvent.DownloadError(uiErrorOf(e)))
            }
        }
    }
}
