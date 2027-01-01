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
import com.inkleaf.domain.repository.LibraryRepository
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
        /** Effective content type per series (remoteId to type) — same value as the type tag. */
        val effectiveTypes: Map<String, ContentType?> = emptyMap(),
    ) : LibraryUiState
    data class Error(val error: UiError) : LibraryUiState
}

/** Short feedback to the UI (Snackbar-like). */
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
    private val libraryRepository: LibraryRepository,
    private val shelfRepository: ShelfRepository,
    private val overrideRepository: SeriesOverrideRepository,
    private val coverPrewarmer: com.inkleaf.app.data.DownloadCoverPrewarmer,
    private val settings: com.inkleaf.domain.repository.SettingsRepository,
) : ViewModel() {

    /** E-Ink display → Library uses pages instead of animated scrolling (#21). */
    val eink: StateFlow<Boolean> = settings.displayMode
        .map { runCatching { com.inkleaf.domain.model.DisplayMode.valueOf(it) }
            .getOrDefault(com.inkleaf.domain.model.DisplayMode.EINK) == com.inkleaf.domain.model.DisplayMode.EINK }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val gridZoom: StateFlow<Float> = settings.libraryGridZoom
        .stateIn(viewModelScope, SharingStarted.Eagerly, 1.0f)

    fun setGridZoom(value: Float) {
        viewModelScope.launch {
            settings.setLibraryGridZoom(value.coerceIn(0.5f, 2.0f))
        }
    }

    private val refreshTrigger = MutableStateFlow(0)
    private val resolveShelfContentType = ResolveShelfContentType()

    /**
     * Effective content type per series — **applies the same rule as the type tag** (library default
     * takes precedence over manual assignment), so the filter matches exactly the visible tag.
     * See [com.inkleaf.app.ui.series.SeriesDetailViewModel].
     */
    private fun resolveTypes(
        series: List<Series>,
        shelves: List<Shelf>,
        overrides: Map<String, ContentType>,
    ): Map<String, ContentType?> =
        series.associate { item ->
            item.remoteId to (resolveShelfContentType(item, shelves) ?: overrides[item.remoteId])
        }

    /** Series with local content → download badge instead of cloud icon. */
    val localSeriesIds: StateFlow<Set<String>> = downloadRepository.downloads
        .map { list -> list.mapTo(mutableSetOf()) { it.seriesRemoteId } as Set<String> }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** (sourceId, remoteId) pairs in the curated library → library badge on the tile. */
    val librarySeriesKeys: StateFlow<Set<Pair<Long, String>>> = libraryRepository.entries()
        .map { entries -> entries.mapTo(mutableSetOf()) { it.sourceId to it.seriesRemoteId } as Set<Pair<Long, String>> }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val state: StateFlow<LibraryUiState> =
        combine(servers.config, refreshTrigger, shelfRepository.shelves) { config, _, shelves ->
            config to shelves
        }
            .flatMapLatest { (config, shelves) ->
                flow {
                    emit(LibraryUiState.Loading)
                    // Multi-source: aggregate over ALL configured sources (Seam A)
                    // e.g., Komga, OPDS, later plugin servers, mixed. Each series carries its
                    // `sourceId` so opening targets the correct source.
                    val sources = active.all()
                    if (config == null || sources.isEmpty()) {
                        // Separate: still show local works, otherwise "no server".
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
                            // Partial success counts: show works from all reachable sources.
                            val series = results.mapNotNull { it.getOrNull() }.flatten()
                            LibraryUiState.Content(
                                series, config,
                                effectiveTypes = resolveTypes(series, shelves, overrides),
                            )
                        } else {
                            // No reachable source → show only locally available works.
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

    /** Spins the refresh button. A dedicated latch (not derived from [LibraryUiState.Loading]) — a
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
                // Load rich series metadata once so the offline detail page shows description/
                // status/genres (the server cannot be queried while offline).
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
                coverPrewarmer.prewarm()  // Prewarm cover offline quickly instead of on-demand rendering.
            }.onFailure { e ->
                events.emit(LibraryEvent.DownloadError(uiErrorOf(e)))
            }
        }
    }
}
