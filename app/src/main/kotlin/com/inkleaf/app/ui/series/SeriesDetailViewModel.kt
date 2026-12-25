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
import com.inkleaf.app.ui.reader.ViewerMode
import com.inkleaf.data.download.DownloadManager
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.ViewerType
import com.inkleaf.domain.repository.DownloadRepository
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
        /** Manually set type  -  pre-selected in the burger menu. */
        val manualContentType: ContentType? = null,
        /** Auto-recognized type (pixel heuristic)  -  hero chip, if no effective type exists. */
        val autoContentType: ContentType? = null,
        /** Library-Default (Priority before manual)  -  for optimistic Recalculation. */
        val libraryDefault: ContentType? = null,
        /** Reading the Series  -  for optimistic Viewer-Recalculation at Type. */
        val readingDirection: ReadingDirection? = null,
    ) : SeriesDetailUiState
    data class Error(val error: UiError) : SeriesDetailUiState
}

/** One-time Feedback to the UI (Snackbar). */
sealed interface SeriesDetailEvent {
    data class DownloadError(val error: UiError) : SeriesDetailEvent
    /** Series-Download cancelled  -  exact a Message, not per Chapter. */
    data object DownloadCancelled : SeriesDetailEvent
}

/** Download-Progress per Book: bookRemoteId → State. */
enum class BookDownloadStatus { REMOTE, DOWNLOADING, LOCAL }

/**
 * Progress a Series-Downloads for the Button-Display: [current]/[total] Chapter
 * ready, [bytesPerSec] current Speed (0 = still unknown). Becomes at
 * ONCE per Second updates, so E-Ink not flickers.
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
    private val settings: SettingsRepository,
    private val coverPrewarmer: com.inkleaf.app.data.DownloadCoverPrewarmer,
) : ViewModel() {

    init {
        // At Open offen remaining (dirty) Progress to Server catch.
        viewModelScope.launch { syncDirtyProgress() }
    }

    private val seriesId: String = checkNotNull(savedStateHandle["seriesId"])
    private val shelfId: Long? = savedStateHandle.get<Long>("shelfId")

    /** Source this Series (Seam A)  -  out the Navigation, not "the first/active". */
    private val sourceId: Long = checkNotNull(savedStateHandle["sourceId"])
    private val resolveViewerType = ResolveViewerType()
    private val resolveShelfContentType = ResolveShelfContentType()

    /** Optimistic Read-Status-Changes (bookRemoteId → read), without Full-Reload. */
    private val _readOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /** Optimistic manual type (box; `null` is a valid value "Auto"). */
    private val _typeOverride = MutableStateFlow<TypeOverride?>(null)

    /**
     * Bumped once background auto-detection persists a verdict, to re-run [baseState] so the freshly
     * detected type drives BOTH the chip and the per-book viewer modes immediately  -  without leaving
     * + re-entering the screen. (Detection writes to a separate table that [servers] config never
     * re-emits, so without this trigger the first open would stay paged until the next visit.)
     */
    private val _autoRefresh = MutableStateFlow(0)

    private val baseState: StateFlow<SeriesDetailUiState> =
        combine(servers.config, _autoRefresh) { config, _ -> config }.flatMapLatest { config ->
            flow {
                emit(SeriesDetailUiState.Loading)
                val source = active.get(sourceId)
                // Online: the Series over the Source (Seam A) load. Offline / no Source: aware as
                // Failure treat, so the Offline-Fallback bottom accesses (local Downloads show).
                val booksResult = if (config != null && source != null) {
                    runCatching { source.books(seriesId) }
                } else {
                    Result.failure(IllegalStateException("offline: source $sourceId unavailable"))
                }
                emit(
                    booksResult.fold(
                        { books ->
                            // Rich Series-Metadata optional reload (Seam A).
                            // Older/deviating Sources can the not  -  then Fallback.
                            val detail = runCatching { source!!.seriesDetail(seriesId) }.getOrNull()
                            buildContent(books, detail, source)
                        },
                        { err ->
                            // Offline / Source not reachable: the local downloaded Volumes this
                            // Series show, instead to block  -  the Reader liest they over the Download-Path.
                            // Otherwise: without Server "no Server", with Server but unreachable a real Error.
                            val allDownloads = downloadRepository.downloads.first()
                            val downloaded = allDownloads.localBooks(seriesId, sourceId)
                            when {
                                // Offline: Volumes + the at Download cached Series-Metadata
                                // (Description/Status/Genres) show, instead a empty Detail.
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
     * Builds the [SeriesDetailUiState.Content] out a Books-List  -  online out the Source, offline
     * from the locally downloaded volumes ([source] == null, [detail] == null). Type/viewer resolution
     * and the persisted Overrides/Auto-Types apply in both Cases; the Pixel-Auto-Detection runs
     * only online (they needs the Source).
     */
    private suspend fun buildContent(
        books: List<Book>,
        detail: Series?,
        source: BrowsableSource?,
    ): SeriesDetailUiState.Content {
        val sid = source?.id ?: sourceId
        // Series: Series-Detail > first Book (seriesTitle) > seriesId
        val resolvedTitle = detail?.title?.takeIf { it.isNotBlank() }
            ?: books.firstOrNull()?.seriesTitle?.takeIf { it.isNotBlank() }
            ?: seriesId
        val seriesForResolve: Series = detail
            ?: Series(id = 0, sourceId = 0, remoteId = seriesId, title = resolvedTitle)
        // Shelf tag applies path-independently: explicit shelfId (when opened through the shelf) OR  -  when
        // opened via Browse/Search without shelfId  -  the shelf comes from the library affiliation of the series.
        val allShelves = shelfRepository.shelves.first()
        val libraryDefault: ContentType? =
            shelfId?.let { id -> allShelves.firstOrNull { it.id == id } }?.defaultContentType
                ?: resolveShelfContentType(seriesForResolve, allShelves)
        val manualType: ContentType? = overrideRepository.get(sid, seriesId)
        // Library has Priority before manual; both feed the Level-4-Fallback.
        val effectiveType: ContentType? = libraryDefault ?: manualType
        // Level 5: persisted Pixel-Suggestion  -  suggests only the Format-Default.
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
     * Public State = loaded Books + optimistic read-/type changes. So update
     * "read mark" and "type assign" immediately only the affected part  -  without full reload
     * (Loading-Flash / E-Ink-Ghosting). Full-Reload only at real Page (Server/Series).
     */
    val state: StateFlow<SeriesDetailUiState> =
        combine(
            baseState, _readOverrides, _typeOverride, readProgressRepository.all,
        ) { base, readOv, typeOv, localProgress ->
            if (base !is SeriesDetailUiState.Content) return@combine base
            var content = base
            // Type optimistic: chip + viewer modes recalculated (library keeps priority).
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
                    // Auto-Suggestion carry, otherwise would the Level-5-Resolution after a manual
                    // setType on the Format-Default (paged) back, although effective null remains.
                    viewerModes = content.books.associate { book ->
                        book.remoteId to mapViewerMode(
                            resolveViewerType(series, book, effective, content.autoContentType),
                        ).name
                    },
                )
            }
            // Local Progress over the Server-Stand lay (higher Page gains, no Regress)
            //  -  so appears the Bookmark immediately/offline.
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
            // Read-Status optimistic show (explicit Action gains).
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

    /** Amount the local existing bookRemoteIds (out DB). Reactive  -  updates itself immediately after Download. */
    val localBookIds: StateFlow<Set<String>> = downloadRepository.downloads
        .map { list -> list.map { it.bookRemoteId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** Global Chapter-Display ("LIST"|"GRID")  -  independent from Content-State (no Reload). */
    val chapterViewMode: StateFlow<String> = settings.chapterViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, "GRID")

    /** Switches the global Chapter-Display to and persisted him. */
    fun setChapterViewMode(mode: String) {
        viewModelScope.launch { settings.setChapterViewMode(mode) }
    }

    /** Books the just downloaded are (local managed). */
    private val _downloadingIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingIds: StateFlow<Set<String>> = _downloadingIds

    /** Download-Progress individual Chapter in Percent (bookRemoteId → 0..100), ≤1×/s updates. */
    private val _bookDownloadPercent = MutableStateFlow<Map<String, Int>>(emptyMap())
    val bookDownloadPercent: StateFlow<Map<String, Int>> = _bookDownloadPercent

    /** One-time Error to the UI. */
    private val _events = MutableSharedFlow<SeriesDetailEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    /** Active Series-Download (null = none runs). */
    private val _downloadProgress = MutableStateFlow<DownloadProgress?>(null)
    val downloadProgress: StateFlow<DownloadProgress?> = _downloadProgress

    /** Ongoing Series-Download  -  for Cancel. */
    private var downloadJob: Job? = null

    /** True from when "Cancel" is pressed until the ongoing chapter ends (button shows Load). */
    private val _cancelling = MutableStateFlow(false)
    val cancelling: StateFlow<Boolean> = _cancelling

    /**
     * Loads ALL still not local existing Chapter the Series sequentially down and
     * reports Progress (Chapter x/y) + Speed over [downloadProgress]. The
     * Speed becomes ≤1×/s new calculated, but between Chapters held (no Blinking).
     */
    fun downloadAll(books: List<Book>) {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            val config = servers.config.first() ?: run {
                _events.emit(SeriesDetailEvent.DownloadError(UiError(ErrorKind.NO_CONNECTION, ""))); return@launch
            }
            val source = active.get(sourceId) ?: run {
                _events.emit(SeriesDetailEvent.DownloadError(UiError(ErrorKind.UNKNOWN, "Source not available"))); return@launch
            }
            val total = books.size
            val pending = books.filter { it.remoteId !in localBookIds.value }
            var done = total - pending.size
            // Online loaded Series-Metadata co-save → Offline-Detail shows they without Server.
            val content = state.value as? SeriesDetailUiState.Content
            val seriesTitle = content?.seriesTitle ?: seriesId
            val seriesCover = "${config.baseUrl}series/$seriesId/thumbnail"
            // Speed over a smooth 1-Seconds-Fenster, the over Chapter
            // away continues  -  the last computed Value remains visible, until a new comes.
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
                        // Abort not as Error report  -  propagate, so the finally one-time accesses.
                        if (e is CancellationException) throw e
                        Log.e(TAG, "Download failed: ${book.title}", e)
                        _events.emit(SeriesDetailEvent.DownloadError(uiErrorOf(e)))
                    }
                    _downloadingIds.update { it - book.remoteId }
                    _bookDownloadPercent.update { it - book.remoteId }
                    done++
                    // Chapter: Counter raise, last known Speed hold.
                    _downloadProgress.value = DownloadProgress(done, total, speed)
                }
            } finally {
                _downloadingIds.value = emptySet()
                _bookDownloadPercent.value = emptyMap()
                _downloadProgress.value = null
                coverPrewarmer.prewarm()  // Cover the frisch loaded Volumes offline fast.
                if (_cancelling.value) {
                    // Exactly one abort message (tryEmit, since the scope here may be cancelled).
                    _events.tryEmit(SeriesDetailEvent.DownloadCancelled)
                    _cancelling.value = false
                }
            }
        }
    }

    /** Breaks the running Series-Download ab (no further Chapter). */
    fun cancelDownloadAll() {
        if (downloadJob?.isActive != true) return
        _cancelling.value = true
        downloadJob?.cancel()
    }

    /** Removed all local Downloads the Series. */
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
                _events.emit(SeriesDetailEvent.DownloadError(UiError(ErrorKind.UNKNOWN, "Source not available")))
                return@launch
            }
            _downloadingIds.update { it + book.remoteId }
            _bookDownloadPercent.update { it + (book.remoteId to 0) }
            runCatching {
                // Network + File-I/O explicit on IO-Dispatcher execute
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
                                // ~1 fps: at 1 Update/s, 100 % immediately (no E-Ink-Flickering).
                                if (pct >= 100 || now - lastTick >= 1000) {
                                    lastTick = now
                                    _bookDownloadPercent.update { it + (book.remoteId to pct) }
                                }
                            }
                        }
                    }
                    Log.i(TAG, "Download saved: ${book.title}")
                }
                coverPrewarmer.prewarm()  // Cover offline fast instead on-demand-Render.
            }.onFailure { e ->
                Log.e(TAG, "Download failed: ${book.title}", e)
                _events.emit(SeriesDetailEvent.DownloadError(uiErrorOf(e)))
            }
            _downloadingIds.update { it - book.remoteId }
            _bookDownloadPercent.update { it - book.remoteId }
        }
    }

    /**
     * Marked a Chapter server-sided as read/unread and loads after the List new,
     * so Checkmark/Bookmark the new Server-Stand show.
     */
    fun setRead(book: Book, read: Boolean) {
        // Immediately optimistic show  -  no Full-Reload the Page.
        _readOverrides.update { it + (book.remoteId to read) }
        viewModelScope.launch {
            val source = active.get(sourceId) as? SyncingSource ?: return@launch
            runCatching { source.setRead(book.remoteId, read, book.pageCount) }
                .onFailure { e ->
                    Log.e(TAG, "Read-Status set failed: ${book.remoteId}", e)
                    _readOverrides.update { it - book.remoteId } // optimistic Update undo
                    _events.emit(SeriesDetailEvent.DownloadError(uiErrorOf(e)))
                }
        }
    }

    /**
     * Points to Work manual a Content to ([type] == null deletes him) and loads new,
     * so Chip and Viewer-Resolution the new Stand show. A Library has still Priority.
     */
    fun setType(type: ContentType?) {
        // Immediately optimistic (Chip + Viewer)  -  no Full-Reload.
        _typeOverride.value = TypeOverride(type)
        viewModelScope.launch {
            val source = active.get(sourceId) ?: return@launch
            runCatching { overrideRepository.set(source.id, seriesId, type) }
                .onFailure {
                    Log.e(TAG, "Type set failed", it)
                    _typeOverride.value = null // optimistic Update undo
                }
        }
    }

    /**
     * Becomes at Open a Chapter to Read called: sets the Progress **local first**
     * (dirty)  -  so appears the Bookmark immediately, also offline  -  and pushes him then to Server.
     */
    fun onOpenChapter(book: Book) {
        viewModelScope.launch {
            readProgressRepository.markProgress(
                sourceId = book.sourceId,
                bookRemoteId = book.remoteId,
                page = book.lastReadPage ?: 1,
                completed = book.readCompleted,
                totalPages = book.pageCount,
            )
            syncDirtyProgress()
        }
    }

    /** Pushes all still not synchronized local Progress to Server (still at Offline). */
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
                .onFailure { Log.w(TAG, "Progress-Sync moved (offline?): ${lp.bookRemoteId}") }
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

    private fun mapViewerMode(type: ViewerType): ViewerMode = when (type) {
        ViewerType.WEBTOON -> ViewerMode.WEBTOON
        ViewerType.COMIC -> ViewerMode.COMIC
        // PAGED and NOVEL deliver both ViewerMode.PAGED; the Roman-Reader selects the
        // Reader-Host based the EPUB-Formats (ReaderContent.Novel), not over the Mode.
        else -> ViewerMode.PAGED
    }

    companion object {
        private const val TAG = "SeriesDetailVM"

        /** Converts Bytes in human-readable Size (KiB/MiB) to. */
        fun humanReadableSize(bytes: Long): String = when {
            bytes <= 0L -> "-"
            bytes < 1024L * 1024L -> "${bytes / 1024} KiB"
            else -> String.format("%.1f MiB", bytes / (1024.0 * 1024.0))
        }
    }
}
