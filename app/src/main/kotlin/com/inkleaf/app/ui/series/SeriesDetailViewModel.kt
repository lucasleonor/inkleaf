package com.inkleaf.app.ui.series

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.data.content.ContentTypeDetector
import com.inkleaf.app.data.localBooks
import com.inkleaf.app.data.localSeriesDetail
import com.inkleaf.app.ui.common.ErrorKind
import com.inkleaf.app.ui.common.UiError
import com.inkleaf.app.ui.common.uiErrorOf
import com.inkleaf.domain.model.ImageReaderMode
import com.inkleaf.data.download.DownloadManager
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.LibraryRepository
import com.inkleaf.domain.repository.ReadProgressRepository
import com.inkleaf.domain.repository.SeriesAutoTypeRepository
import com.inkleaf.domain.repository.SeriesOverrideRepository
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.repository.ShelfRepository
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SyncingSource
import com.inkleaf.domain.usecase.ResolveShelfContentType
import com.inkleaf.domain.usecase.ResolveViewerType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface SeriesDetailUiState {
    data object Loading : SeriesDetailUiState
    data object NoServer : SeriesDetailUiState
    data class Content(
        val books: List<Book>,
        val seriesTitle: String,
        val seriesRemoteId: String,
        val seriesSummary: String? = null,
        val seriesStatus: String? = null,
        val seriesGenres: List<String> = emptyList(),
        val viewerModes: Map<String, String> = emptyMap(),
        /** Effective type (library ?: manual); `null` = unknown → for the chip. */
        val effectiveContentType: ContentType? = null,
        /** Manually set type — preselects the burger menu. */
        val manualContentType: ContentType? = null,
        /** Auto-detected type (pixel heuristic) — hero chip when no effective type exists. */
        val autoContentType: ContentType? = null,
        /** Library default (takes precedence over manual) — for optimistic recomputation. */
        val libraryDefault: ContentType? = null,
        /** Reading direction of the series — for optimistic viewer recomputation on type change. */
        val readingDirection: ReadingDirection? = null,
    ) : SeriesDetailUiState
    data class Error(val error: UiError) : SeriesDetailUiState
}

/** One-time feedback to the UI (snackbar). */
sealed interface SeriesDetailEvent {
    data class DownloadError(val error: UiError) : SeriesDetailEvent
    /** Series download cancelled — exactly one message, not per chapter. */
    data object DownloadCancelled : SeriesDetailEvent
}

/** Download progress per book: bookRemoteId → state. */
enum class BookDownloadStatus { REMOTE, DOWNLOADING, LOCAL }

/**
 * Progress of a series download for the button display: [current]/[total] chapters
 * done, [bytesPerSec] current speed (0 = not yet known). Updated at most once per
 * second so E-Ink doesn't flicker.
 */
data class DownloadProgress(val current: Int, val total: Int, val bytesPerSec: Long)

/** Box for an optimistic type assignment; [type] == null means "Auto" (no override). */
private data class TypeOverride(val type: ContentType?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SeriesDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val servers: ServerRepository,
    private val active: ActiveSource,
    private val downloadManager: DownloadManager,
    private val downloadRepository: DownloadRepository,
    private val shelfRepository: ShelfRepository,
    private val overrideRepository: SeriesOverrideRepository,
    private val autoTypeRepository: SeriesAutoTypeRepository,
    private val detector: ContentTypeDetector,
    private val readProgressRepository: ReadProgressRepository,
    private val libraryRepository: LibraryRepository,
    private val settings: SettingsRepository,
    private val coverPrewarmer: com.inkleaf.app.data.DownloadCoverPrewarmer,
) : ViewModel() {

    init {
        // On open, catch up on leftover (dirty) progress to the server.
        viewModelScope.launch { syncDirtyProgress() }
    }

    private val seriesId: String = checkNotNull(savedStateHandle["seriesId"])
    private val shelfId: Long? = savedStateHandle.get<Long>("shelfId")

    /** Source of this series (seam A) — from navigation, not "the first/active" one. */
    private val sourceId: Long = checkNotNull(savedStateHandle["sourceId"])
    private val resolveViewerType = ResolveViewerType()
    private val resolveShelfContentType = ResolveShelfContentType()

    /** Optimistic read-status changes (bookRemoteId → read), without a full reload. */
    private val _readOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /** Optimistic manual type (boxed, since `null` is a valid value "Auto"). */
    private val _typeOverride = MutableStateFlow<TypeOverride?>(null)

    /**
     * Bumped once background auto-detection persists a verdict, to re-run [baseState] so the freshly
     * detected type drives BOTH the chip and the per-book viewer modes immediately — without leaving
     * + re-entering the screen. (Detection writes to a separate table that [servers] config never
     * re-emits, so without this trigger the first open would stay paged until the next visit.)
     */
    private val _autoRefresh = MutableStateFlow(0)

    private val baseState: StateFlow<SeriesDetailUiState> =
        combine(servers.config, _autoRefresh) { config, _ -> config }.flatMapLatest { config ->
            flow {
                emit(SeriesDetailUiState.Loading)
                val source = active.get(sourceId)
                // Online: load the series via the source (seam A). Offline / no source: deliberately treat
                // as a failure so the offline fallback below kicks in (show local downloads).
                val booksResult = if (config != null && source != null) {
                    runCatching { source.books(seriesId) }
                } else {
                    Result.failure(IllegalStateException("offline: source $sourceId unavailable"))
                }
                emit(
                    booksResult.fold(
                        { books ->
                            // Optionally load rich series metadata (seam A).
                            // Older/divergent sources can't do that — then fallback.
                            val detail = runCatching { source!!.seriesDetail(seriesId) }.getOrNull()
                            buildContent(books, detail, source)
                        },
                        { err ->
                            // Offline / source unreachable: show this series' locally downloaded volumes
                            // instead of blocking — the reader reads them via the download path.
                            // Otherwise: no server → "no server", but server present yet unreachable → a real error.
                            val allDownloads = downloadRepository.downloads.first()
                            val downloaded = allDownloads.localBooks(seriesId, sourceId)
                            when {
                                // Offline: show volumes + the series metadata cached during download
                                // (description/status/genres) instead of an empty detail page.
                                downloaded.isNotEmpty() -> buildContent(
                                    downloaded,
                                    detail = allDownloads.localSeriesDetail(seriesId, sourceId),
                                    source = null,
                                )
                                config == null || source == null -> SeriesDetailUiState.NoServer
                                else -> SeriesDetailUiState.Error(uiErrorOf(err))
                            }
                        },
                    ),
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SeriesDetailUiState.Loading)

    /**
     * Builds the [SeriesDetailUiState.Content] from a book list — online from the source, offline
     * from the locally downloaded volumes ([source] == null, [detail] == null). Type/viewer resolution
     * and the persisted overrides/auto types apply in both cases; pixel auto-detection only runs
     * online (it needs the source).
     */
    private suspend fun buildContent(
        books: List<Book>,
        detail: Series?,
        source: BrowsableSource?,
    ): SeriesDetailUiState.Content {
        val sid = source?.id ?: sourceId
        // Series title: series detail > first book (seriesTitle) > seriesId
        val resolvedTitle = detail?.title?.takeIf { it.isNotBlank() }
            ?: books.firstOrNull()?.seriesTitle?.takeIf { it.isNotBlank() }
            ?: seriesId
        val seriesForResolve: Series = detail
            ?: Series(id = 0, sourceId = 0, remoteId = seriesId, title = resolvedTitle)
        // Apply the shelf tag path-independently: explicit shelfId (opened via the shelf) OR — when
        // opened via browse/search without shelfId — the shelf via the series' library membership.
        val allShelves = shelfRepository.shelves.first()
        val libraryDefault: ContentType? =
            shelfId?.let { id -> allShelves.firstOrNull { it.id == id } }?.defaultContentType
                ?: resolveShelfContentType(seriesForResolve, allShelves)
        val manualType: ContentType? = overrideRepository.get(sid, seriesId)
        // Library takes precedence over manual; both feed the tier-4 fallback.
        val effectiveType: ContentType? = libraryDefault ?: manualType
        // Tier 5: persisted pixel suggestion — only beats the format default.
        val autoType: ContentType? = autoTypeRepository.get(sid, seriesId)
        val viewerModes = books.associate { book ->
            book.remoteId to mapViewerMode(
                resolveViewerType(seriesForResolve, book, effectiveType, autoType),
            ).name
        }
        // Detect off the read path (online only); when it lands a verdict, bump _autoRefresh so
        // baseState re-runs and the new type drives the chip + viewer modes now.
        if (autoType == null && source != null) {
            viewModelScope.launch {
                val verdict = runCatching { detector.detectIfNeeded(source, seriesId, books) }.getOrNull()
                if (verdict != null) _autoRefresh.update { it + 1 }
            }
        }
        return SeriesDetailUiState.Content(
            books = books,
            seriesTitle = resolvedTitle,
            seriesRemoteId = seriesId,
            seriesSummary = detail?.summary,
            seriesStatus = detail?.status,
            seriesGenres = detail?.genres ?: emptyList(),
            viewerModes = viewerModes,
            effectiveContentType = effectiveType,
            manualContentType = manualType,
            autoContentType = autoType,
            libraryDefault = libraryDefault,
            readingDirection = seriesForResolve.readingDirection,
        )
    }

    /**
     * Public state = loaded books + optimistic read/type changes. So "mark as read"
     * and "assign type" update only the affected part immediately — without a full reload
     * (loading flash / E-Ink ghosting). Full reload only on a real page change (server/series).
     */
    val state: StateFlow<SeriesDetailUiState> =
        combine(
            baseState, _readOverrides, _typeOverride, readProgressRepository.all,
        ) { base, readOv, typeOv, localProgress ->
            if (base !is SeriesDetailUiState.Content) return@combine base
            var content = base
            // Type optimistic: recompute chip + viewer modes (library keeps precedence).
            if (typeOv != null) {
                val manual = typeOv.type
                val effective = content.libraryDefault ?: manual
                val series = Series(
                    id = 0, sourceId = 0, remoteId = content.seriesRemoteId,
                    title = content.seriesTitle, readingDirection = content.readingDirection,
                )
                content = content.copy(
                    manualContentType = manual,
                    effectiveContentType = effective,
                    // Carry the auto suggestion along, otherwise the tier-5 resolution would fall back to
                    // the format default (paged) after a manual setType even though effective stays null.
                    viewerModes = content.books.associate { book ->
                        book.remoteId to mapViewerMode(
                            resolveViewerType(series, book, effective, content.autoContentType),
                        ).name
                    },
                )
            }
            // Overlay local progress on top of the server state (higher page wins, no regression)
            // — so the bookmark appears immediately/offline.
            if (localProgress.isNotEmpty()) {
                content = content.copy(
                    books = content.books.map { b ->
                        localProgress[b.remoteId]?.let { lp ->
                            val page = maxOf(b.lastReadPage ?: 0, lp.page)
                            b.copy(
                                lastReadPage = page.takeIf { it > 0 },
                                readCompleted = b.readCompleted || lp.completed,
                            )
                        } ?: b
                    },
                )
            }
            // Show read status optimistically (explicit action wins).
            if (readOv.isNotEmpty()) {
                content = content.copy(
                    books = content.books.map { b ->
                        readOv[b.remoteId]?.let { read ->
                            b.copy(readCompleted = read, lastReadPage = if (read) b.pageCount else null)
                        } ?: b
                    },
                )
            }
            content
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SeriesDetailUiState.Loading)

    /** Set of locally present bookRemoteIds (from the DB). Reactive — updates immediately after a download. */
    val localBookIds: StateFlow<Set<String>> = downloadRepository.downloads
        .map { list -> list.map { it.bookRemoteId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** Whether this series is in the curated library (drives the header toggle). */
    val inLibrary: StateFlow<Boolean> = libraryRepository.entries()
        .map { list -> list.any { it.sourceId == sourceId && it.seriesRemoteId == seriesId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Adds/removes this series from the curated library; the cached title is the resolved one. */
    fun toggleLibrary() {
        viewModelScope.launch {
            val title = (state.value as? SeriesDetailUiState.Content)?.seriesTitle ?: seriesId
            if (inLibrary.value) {
                libraryRepository.remove(sourceId, seriesId)
            } else {
                libraryRepository.add(sourceId, seriesId, title)
            }
        }
    }

    /** Global chapter display mode ("LIST"|"GRID") — independent of the content state (no reload). */
    val chapterViewMode: StateFlow<String> = settings.chapterViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, "GRID")

    /** Toggles the global chapter display mode and persists it. */
    fun setChapterViewMode(mode: String) {
        viewModelScope.launch { settings.setChapterViewMode(mode) }
    }

    /** Books currently being downloaded (managed locally). */
    private val _downloadingIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingIds: StateFlow<Set<String>> = _downloadingIds

    /** Download progress of individual chapters in percent (bookRemoteId → 0..100), updated ≤1×/s. */
    private val _bookDownloadPercent = MutableStateFlow<Map<String, Int>>(emptyMap())
    val bookDownloadPercent: StateFlow<Map<String, Int>> = _bookDownloadPercent

    /** One-time error messages to the UI. */
    private val _events = MutableSharedFlow<SeriesDetailEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    /** Active series download (null = none running). */
    private val _downloadProgress = MutableStateFlow<DownloadProgress?>(null)
    val downloadProgress: StateFlow<DownloadProgress?> = _downloadProgress

    /** Running series download — for cancellation. */
    private var downloadJob: Job? = null

    /** True from "Cancel" pressed until the running chapter finishes (button shows a spinner). */
    private val _cancelling = MutableStateFlow(false)
    val cancelling: StateFlow<Boolean> = _cancelling

    /**
     * Downloads ALL not-yet-local chapters of the series one after another and
     * reports progress (chapter x/y) + speed via [downloadProgress]. The speed is
     * recomputed ≤1×/s but kept between chapters (no blinking).
     */
    fun downloadAll(books: List<Book>) {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            val config = servers.config.first() ?: run {
                _events.emit(SeriesDetailEvent.DownloadError(UiError(ErrorKind.NO_CONNECTION, ""))); return@launch
            }
            val source = active.get(sourceId) ?: run {
                _events.emit(SeriesDetailEvent.DownloadError(UiError(ErrorKind.UNKNOWN, "Source unavailable"))); return@launch
            }
            val total = books.size
            val pending = books.filter { it.remoteId !in localBookIds.value }
            var done = total - pending.size
            // Persist the online-loaded series metadata → the offline detail page shows it without a server.
            val content = state.value as? SeriesDetailUiState.Content
            val seriesTitle = content?.seriesTitle ?: seriesId
            val seriesCover = "${config.baseUrl}series/$seriesId/thumbnail"
            // Speed over a sliding 1-second window that continues across chapter boundaries —
            // the last computed value stays visible until a new one arrives.
            var windowStart = android.os.SystemClock.elapsedRealtime()
            var windowBytes = 0L
            var speed = 0L
            _downloadProgress.value = DownloadProgress(done, total, 0L)
            try {
                for (book in pending) {
                    _downloadingIds.update { it + book.remoteId }
                    _bookDownloadPercent.update { it + (book.remoteId to 0) }
                    runCatching {
                        withContext(Dispatchers.IO) {
                            var fileLastRead = 0L
                            downloadManager.store(
                                bookRemoteId = book.remoteId,
                                sourceId = book.sourceId,
                                seriesRemoteId = seriesId,
                                title = book.title,
                                format = book.format.name,
                                totalPages = book.pageCount,
                                seriesTitle = seriesTitle,
                                seriesCoverUrl = seriesCover,
                                number = book.number,
                                seriesSummary = content?.seriesSummary,
                                seriesStatus = content?.seriesStatus,
                                seriesGenres = content?.seriesGenres ?: emptyList(),
                            ) { out ->
                                source.downloadTo(book.remoteId, out) { read, fileTotal ->
                                    windowBytes += read - fileLastRead
                                    fileLastRead = read
                                    val now = android.os.SystemClock.elapsedRealtime()
                                    val elapsed = now - windowStart
                                    if (elapsed >= 1000) {
                                        speed = windowBytes * 1000 / elapsed
                                        windowStart = now
                                        windowBytes = 0L
                                        _downloadProgress.value = DownloadProgress(done, total, speed)
                                        if (fileTotal > 0) {
                                            val pct = (read * 100 / fileTotal).toInt().coerceIn(0, 100)
                                            _bookDownloadPercent.update { it + (book.remoteId to pct) }
                                        }
                                    }
                                }
                            }
                        }
                    }.onFailure { e ->
                        // Don't report cancellation as an error — rethrow so the finally triggers exactly once.
                        if (e is CancellationException) throw e
                        Log.e(TAG, "Download failed: ${book.title}", e)
                        _events.emit(SeriesDetailEvent.DownloadError(uiErrorOf(e)))
                    }
                    _downloadingIds.update { it - book.remoteId }
                    _bookDownloadPercent.update { it - book.remoteId }
                    done++
                    // Chapter boundary: increment the counter, keep the last known speed.
                    _downloadProgress.value = DownloadProgress(done, total, speed)
                }
            } finally {
                _downloadingIds.value = emptySet()
                _bookDownloadPercent.value = emptyMap()
                _downloadProgress.value = null
                coverPrewarmer.prewarm()  // Covers of the freshly downloaded volumes fast offline.
                if (_cancelling.value) {
                    // Exactly ONE cancellation message (tryEmit, since the scope may already be cancelled here).
                    _events.tryEmit(SeriesDetailEvent.DownloadCancelled)
                    _cancelling.value = false
                }
            }
        }
    }

    /** Cancels the running series download (no further chapter). */
    fun cancelDownloadAll() {
        if (downloadJob?.isActive != true) return
        _cancelling.value = true
        downloadJob?.cancel()
    }

    /** Removes all local downloads of the series. */
    fun removeAll(books: List<Book>) {
        viewModelScope.launch {
            books.forEach { book ->
                runCatching { downloadManager.delete(book.remoteId) }
                    .onFailure { Log.e(TAG, "Delete failed: ${book.remoteId}", it) }
            }
        }
    }


    fun download(book: Book) {
        viewModelScope.launch {
            val config = servers.config.first() ?: run {
                _events.emit(SeriesDetailEvent.DownloadError(UiError(ErrorKind.NO_CONNECTION, "")))
                return@launch
            }
            val source = active.get(sourceId) ?: run {
                _events.emit(SeriesDetailEvent.DownloadError(UiError(ErrorKind.UNKNOWN, "Source unavailable")))
                return@launch
            }
            _downloadingIds.update { it + book.remoteId }
            _bookDownloadPercent.update { it + (book.remoteId to 0) }
            runCatching {
                // Run network + file I/O explicitly on the IO dispatcher
                withContext(Dispatchers.IO) {
                    var lastTick = 0L
                    val content = state.value as? SeriesDetailUiState.Content
                    downloadManager.store(
                        bookRemoteId = book.remoteId,
                        sourceId = book.sourceId,
                        seriesRemoteId = seriesId,
                        title = book.title,
                        format = book.format.name,
                        totalPages = book.pageCount,
                        seriesTitle = content?.seriesTitle ?: seriesId,
                        seriesCoverUrl = "${config.baseUrl}series/$seriesId/thumbnail",
                        number = book.number,
                        seriesSummary = content?.seriesSummary,
                        seriesStatus = content?.seriesStatus,
                        seriesGenres = content?.seriesGenres ?: emptyList(),
                    ) { out ->
                        source.downloadTo(book.remoteId, out) { read, total ->
                            if (total > 0) {
                                val now = android.os.SystemClock.elapsedRealtime()
                                val pct = (read * 100 / total).toInt().coerceIn(0, 100)
                                // ~1 fps: at most 1 update/s, 100% immediately (no E-Ink flicker).
                                if (pct >= 100 || now - lastTick >= 1000) {
                                    lastTick = now
                                    _bookDownloadPercent.update { it + (book.remoteId to pct) }
                                }
                            }
                        }
                    }
                    Log.i(TAG, "Download saved: ${book.title}")
                }
                coverPrewarmer.prewarm()  // Cover offline fast instead of on-demand render.
            }.onFailure { e ->
                Log.e(TAG, "Download failed: ${book.title}", e)
                _events.emit(SeriesDetailEvent.DownloadError(uiErrorOf(e)))
            }
            _downloadingIds.update { it - book.remoteId }
            _bookDownloadPercent.update { it - book.remoteId }
        }
    }

    /**
     * Marks a chapter as read/unread server-side and reloads the list afterwards,
     * so checkmarks/bookmarks show the new server state.
     */
    fun setRead(book: Book, read: Boolean) {
        // Show optimistically right away — no full reload of the page.
        _readOverrides.update { it + (book.remoteId to read) }
        viewModelScope.launch {
            val source = active.get(sourceId) as? SyncingSource ?: return@launch
            runCatching { source.setRead(book.remoteId, read, book.pageCount) }
                .onFailure { e ->
                    Log.e(TAG, "Setting read status failed: ${book.remoteId}", e)
                    _readOverrides.update { it - book.remoteId } // roll back the optimistic update
                    _events.emit(SeriesDetailEvent.DownloadError(uiErrorOf(e)))
                }
        }
    }

    /**
     * Manually assigns a content type to this work ([type] == null deletes it) and reloads,
     * so chip and viewer resolution show the new state. A library still takes precedence.
     */
    fun setType(type: ContentType?) {
        // Optimistic immediately (chip + viewer) — no full reload.
        _typeOverride.value = TypeOverride(type)
        viewModelScope.launch {
            val source = active.get(sourceId) ?: return@launch
            runCatching { overrideRepository.set(source.id, seriesId, type) }
                .onFailure {
                    Log.e(TAG, "Setting type failed", it)
                    _typeOverride.value = null // roll back the optimistic update
                }
        }
    }

    /**
     * Called when a chapter is opened for reading: sets the progress **locally first**
     * (dirty) — so the bookmark appears immediately, even offline — and then pushes it to the server.
     */
    fun onOpenChapter(book: Book) {
        viewModelScope.launch {
            readProgressRepository.markProgress(
                sourceId = book.sourceId,
                bookRemoteId = book.remoteId,
                page = book.lastReadPage ?: 1,
                completed = book.readCompleted,
                totalPages = book.pageCount,
                seriesRemoteId = seriesId,
            )
            syncDirtyProgress()
        }
    }

    /** Pushes all not-yet-synchronized local progress to the server (silent when offline). */
    private suspend fun syncDirtyProgress() {
        val source = active.get(sourceId) as? SyncingSource ?: return
        readProgressRepository.dirty().forEach { lp ->
            runCatching {
                source.pushProgress(
                    lp.bookRemoteId,
                    ReadProgress(
                        bookId = 0,
                        page = lp.page,
                        totalPages = lp.totalPages,
                        completed = lp.completed,
                        updatedAt = lp.updatedAt,
                    ),
                )
            }.onSuccess { readProgressRepository.markSynced(lp.bookRemoteId) }
                .onFailure { Log.w(TAG, "Progress sync postponed (offline?): ${lp.bookRemoteId}") }
        }
    }

    fun removeDownload(bookRemoteId: String) {
        viewModelScope.launch {
            runCatching {
                downloadManager.delete(bookRemoteId)
            }.onFailure { e ->
                Log.e(TAG, "Delete failed: $bookRemoteId", e)
                _events.emit(SeriesDetailEvent.DownloadError(uiErrorOf(e)))
            }
        }
    }

    private fun mapViewerMode(type: ReaderKind): ImageReaderMode = when (type) {
        ReaderKind.WEBTOON -> ImageReaderMode.WEBTOON
        ReaderKind.COMIC -> ImageReaderMode.COMIC
        // PAGED and NOVEL both yield ImageReaderMode.PAGED; the novel reader is chosen by the
        // reader host based on the EPUB format (ReaderContent.Novel), not via the mode.
        else -> ImageReaderMode.PAGED
    }

    companion object {
        private const val TAG = "SeriesDetailVM"

        /** Converts bytes into a human-readable size (KiB/MiB). */
        fun humanReadableSize(bytes: Long): String = when {
            bytes <= 0L -> "–"
            bytes < 1024L * 1024L -> "${bytes / 1024} KiB"
            else -> String.format("%.1f MiB", bytes / (1024.0 * 1024.0))
        }
    }
}
