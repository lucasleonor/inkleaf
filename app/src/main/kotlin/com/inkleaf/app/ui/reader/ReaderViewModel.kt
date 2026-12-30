package com.inkleaf.app.ui.reader

import com.inkleaf.domain.model.ImageReaderMode
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.data.render.RenderedPageStore
import com.inkleaf.app.di.ApplicationScope
import com.inkleaf.app.data.coil.RenderedPageImage
import com.inkleaf.app.data.coil.SourceImage
import com.inkleaf.app.work.ScreenSaverScheduler
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.app.ui.common.ErrorKind
import com.inkleaf.app.ui.common.UiError
import com.inkleaf.app.ui.common.uiErrorOf
import com.inkleaf.domain.eink.HardwareButton
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.DisplayMode
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.reader.WebtoonChapter
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.SeriesAutoTypeRepository
import com.inkleaf.domain.repository.SeriesOverrideRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.repository.ShelfRepository
import com.inkleaf.domain.usecase.ResolveReaderForBook
import com.inkleaf.domain.usecase.ReaderResolution
import com.inkleaf.domain.usecase.ResolveShelfContentType
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SyncingSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * **Reader host**: loads the book, manages book changes at the edges (auto-advance), the
 * hardware buttons (paged mode), progress (progress push) and the shared
 * pager state (`requestedPage`/`currentPage`). Type-specific state lives in the
 * dedicated ViewModels: [MangaReaderViewModel] (spreads), [WebtoonReaderViewModel] (frame jumps),
 * [ComicReaderViewModel], [NovelReaderViewModel].
 */
/** One-shot prompt event: the reader resolution needs a user decision (dialogs land in T5/T3). */
sealed interface TypePrompt {
    /** Content type unknown -> ask what the series is. */
    data object UnknownContentType : TypePrompt

    /** Non-EPUB file + ContentType NOVEL -> pick an image reader mode. */
    data object InvalidNovel : TypePrompt
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val active: ActiveSource,
    private val bus: HardwareButtonBus,
    private val downloadRepository: DownloadRepository,
    private val renderedPages: RenderedPageStore,
    private val settings: SettingsRepository,
    private val shelfRepository: ShelfRepository,
    private val overrideRepository: SeriesOverrideRepository,
    private val autoTypeRepository: SeriesAutoTypeRepository,
    private val screenSaverScheduler: ScreenSaverScheduler,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val resolveShelfContentType = ResolveShelfContentType()

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    /** Source of this work (seam A) — from navigation, not "the first/active" one. */
    private val routeSourceId: Long = checkNotNull(savedStateHandle["sourceId"])

    /** Route-scoped identity, identical for every reader of this book (used by stats tracking). */
    val bookRemoteId: String get() = bookId
    val sourceId: Long get() = routeSourceId

    private val format: BookFormat = runCatching {
        BookFormat.valueOf(savedStateHandle.get<String>("format") ?: "CBZ")
    }.getOrDefault(BookFormat.CBZ)

    /** If true, ignore the local download and always stream. */
    private val forceStream: Boolean = savedStateHandle.get<Boolean>("stream") ?: false

    /** Series content type from the nav route (nullable); preferred over the viewerMode arg. */
    private val contentTypeArg: ContentType? =
        savedStateHandle.get<String>("contentType")
            ?.let { runCatching { ContentType.valueOf(it) }.getOrNull() }

    /** Format-first resolution (BookFormat -> ContentType -> ImageReaderMode). */
    val resolution: ReaderResolution = ResolveReaderForBook()(format, contentTypeArg)

    /** Fallback viewer mode from the nav arg, used while the resolution needs a user prompt. */
    private val fallbackViewerMode: ImageReaderMode = runCatching {
        ImageReaderMode.valueOf(savedStateHandle.get<String>("viewerMode") ?: "PAGED")
    }.getOrDefault(ImageReaderMode.PAGED)

    private val initialViewerMode: ImageReaderMode = when (val r = resolution) {
        is ReaderResolution.Image -> r.mode
        else -> fallbackViewerMode
    }

    /** Prompt state, set once when the resolution cannot pick a reader on its own (dialogs land in T5/T3). */
    private val _typePrompt = MutableStateFlow<TypePrompt?>(null)
    val typePrompt: StateFlow<TypePrompt?> = _typePrompt.asStateFlow()

    private val _content = MutableStateFlow<ReaderContent>(ReaderContent.Loading)
    val content: StateFlow<ReaderContent> = _content.asStateFlow()

    /** Page requested by buttons; the pager observes this and scrolls. */
    private val _requestedPage = MutableStateFlow(-1)
    val requestedPage: StateFlow<Int> = _requestedPage.asStateFlow()

    private val _currentPage = MutableStateFlow(0)

    private val _previousPage = MutableStateFlow<Int?>(null)
    /** Position before the last scrubber jump (Kindle-style "Back to…", #26). */
    val previousPage: StateFlow<Int?> = _previousPage.asStateFlow()

    private val _readingDirection = MutableStateFlow<ReadingDirection?>(null)
    /** Reading direction of the series (RTL for manga) — drives reverseLayout and tap zones. */
    val readingDirection: StateFlow<ReadingDirection?> = _readingDirection.asStateFlow()

    private val _nextBook = MutableStateFlow<Book?>(null)
    /** Next book in the series (in the order of books(seriesId)) — for auto-advance at the end. */
    val nextBook: StateFlow<Book?> = _nextBook.asStateFlow()

    private val _previousBook = MutableStateFlow<Book?>(null)
    /** Previous book in the series — for "previous on the first page". */
    val previousBook: StateFlow<Book?> = _previousBook.asStateFlow()

    /** One-shot event: switch to the next book (auto-advance at the end of the book). */
    private val _advanceToNext = MutableSharedFlow<Book>(extraBufferCapacity = 1)
    val advanceToNext: SharedFlow<Book> = _advanceToNext.asSharedFlow()

    /** One-shot event: switch to the previous book (previous on the first page). */
    private val _goToPrevious = MutableSharedFlow<Book>(extraBufferCapacity = 1)
    val goToPrevious: SharedFlow<Book> = _goToPrevious.asSharedFlow()

    /** Notice to the reader host (e.g. "no next book" on the last page). */
    private val _notice = MutableSharedFlow<ReaderNotice>(extraBufferCapacity = 1)
    val notice: SharedFlow<ReaderNotice> = _notice.asSharedFlow()

    val autoAdvance: StateFlow<Boolean> = settings.readerAutoAdvance
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Slot edges of the pager, reported by the MangaReaderScreen (only the screen knows the spread layout). */
    private var atStart = false
    private var atEnd = false

    val viewerMode = MutableStateFlow(initialViewerMode)

    /** RTL for this title: drives reverseLayout, tap zones and spread order in the paged reader. */
    private val _isRtl = MutableStateFlow(false)
    val isRtl: StateFlow<Boolean> = _isRtl.asStateFlow()

    /**
     * Explicit series metadata wins: RTL (and VERTICAL, which also reads right-to-left in a
     * paged viewer) → true, LTR/WEBTOON → false. When the source reports no direction (#20),
     * a MANGA content type defaults to RTL — resolved with the same priority as the series
     * detail screen: shelf default → manual override → auto-detected type. Western
     * comics/books stay LTR.
     */
    private fun resolveRtl(source: BrowsableSource?) {
        if (source == null) return
        viewModelScope.launch {
            _isRtl.value = runCatching {
                val seriesId = source.seriesIdOf(bookId)
                val series = source.seriesDetail(seriesId)
                when (series?.readingDirection) {
                    ReadingDirection.RTL, ReadingDirection.VERTICAL -> true
                    ReadingDirection.LTR, ReadingDirection.WEBTOON -> false
                    null -> effectiveContentType(
                        series ?: Series(id = 0, sourceId = source.id, remoteId = seriesId, title = seriesId),
                    ) == ContentType.MANGA
                }
            }.getOrDefault(false)
        }
    }

    /** Shelf default → manual override → auto-detected type (mirrors SeriesDetailViewModel). */
    private suspend fun effectiveContentType(series: Series): ContentType? =
        resolveShelfContentType(series, shelfRepository.shelves.first())
            ?: overrideRepository.get(routeSourceId, series.remoteId)
            ?: autoTypeRepository.get(routeSourceId, series.remoteId)

    /** App-wide display mode (EINK/SMARTPHONE) for the reader. */
    val displayMode: StateFlow<DisplayMode> = settings.displayMode
        .map { runCatching { DisplayMode.valueOf(it) }.getOrDefault(DisplayMode.EINK) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DisplayMode.EINK)

    /**
     * User picked an image viewer in the `ImageReaderModeDialog` (InvalidNovel case: image file
     * with ContentType NOVEL). Applies the mode, opens the reader with it and persists the
     * choice as the series content-type override, so the dialog does not reappear on the next
     * open.
     */
    fun selectImageReaderMode(mode: ImageReaderMode) {
        viewerMode.value = mode
        _typePrompt.value = null
        loadBook()
        screenSaverScheduler.schedule(routeSourceId, bookId, mode, format)
        viewModelScope.launch {
            val contentType = when (mode) {
                ImageReaderMode.PAGED -> ContentType.MANGA
                ImageReaderMode.WEBTOON -> ContentType.WEBTOON
                ImageReaderMode.COMIC -> ContentType.COMIC
            }
            val source = active.get(routeSourceId) ?: return@launch
            overrideRepository.set(routeSourceId, source.seriesIdOf(bookId), contentType)
        }
    }

    /**
     * Dismisses the type prompt without a pick. For [TypePrompt.InvalidNovel] this means
     * "do not open the reader at all" — the route navigates back on dismiss.
     */
    fun dismissTypePrompt() {
        _typePrompt.value = null
    }

    init {
        _typePrompt.value = when (resolution) {
            ReaderResolution.UnknownContentType -> TypePrompt.UnknownContentType
            ReaderResolution.InvalidNovel -> TypePrompt.InvalidNovel
            else -> null
        }
        // InvalidNovel: the reader must not open before the user picks a viewer — wait for
        // [selectImageReaderMode]; cancel navigates back from the route instead.
        if (resolution != ReaderResolution.InvalidNovel) {
            loadBook()
            screenSaverScheduler.schedule(routeSourceId, bookId, viewerMode.value, format)
        }
        collectButtonEvents()
    }

    private fun loadBook() = viewModelScope.launch {
        runCatching {
            // EPUB goes through the novel reader (crengine reflow): only signal the mode;
            // the NovelReaderViewModel loads the bytes itself via the same mechanism
            // (local download or stream). No MuPDF.
            if (format == BookFormat.EPUB) {
                // No resolveSeriesMeta in novel mode: only the MangaReaderScreen reads
                // _readingDirection, and _nextBook/advanceToNext are only reachable from the
                // ReaderContent.Pages branch of onPageSettled — here the three source requests
                // (seriesIdOf/seriesDetail/books) per open would be wasted.
                _content.value = ReaderContent.Novel
                return@launch
            }

            // First check whether it is available locally — unless forceStream is set.
            // Local download = whole file → MuPDF render, regardless of the mode.
            if (!forceStream && downloadRepository.get(bookId) != null) {
                val src = active.get(routeSourceId)
                resolveRtl(src)
                loadRendered(src)
                return@launch
            }

            // No local download (or forceStream) → stream via this work's source.
            val source = active.get(routeSourceId)
            resolveRtl(source)
            if (source == null) {
                _content.value = ReaderContent.Error(UiError(ErrorKind.NO_CONNECTION, ""))
                return@launch
            }

            if (viewerMode.value == ImageReaderMode.WEBTOON) {
                loadWebtoonStrip(source)
            } else {
                val pages = source.pages(bookId)
                if (pages.isEmpty()) {
                    // Source cannot stream pages (OPDS without PSE, LocalSource PDF/CBR)
                    // → render whole file via MuPDF. loadRendered resolves the series metadata
                    // itself — don't do it again here, otherwise duplicate network fetches.
                    loadRendered(source)
                } else {
                    resolveSeriesMeta(source)
                    val startPage = runCatching { (source as? SyncingSource)?.pullProgress(bookId) }
                        .getOrNull()
                        ?.let { progress -> (progress.page - 1).coerceIn(0, pages.size - 1) }
                        ?: 0
                    _currentPage.value = startPage
                    _content.value = ReaderContent.Pages(
                        pages = pages.map { SourceImage(source.id, bookId, it.pageNumber) },
                        initialPage = startPage,
                    )
                }
            }
        }.onFailure { e ->
            _content.value = ReaderContent.Error(uiErrorOf(e))
        }
    }

    /**
     * Reads series metadata (reading direction) and the next book of the series —
     * does not fail the reader if the source cannot provide it.
     */
    private suspend fun resolveSeriesMeta(source: BrowsableSource?) {
        if (source == null) return
        runCatching {
            val seriesId = source.seriesIdOf(bookId)
            _readingDirection.value = source.seriesDetail(seriesId)?.readingDirection
            val books = source.books(seriesId)
            val idx = books.indexOfFirst { it.remoteId == bookId }
            _nextBook.value = if (idx >= 0 && idx < books.size - 1) books[idx + 1] else null
            _previousBook.value = if (idx > 0) books[idx - 1] else null
        }
    }

    /**
     * Whole-file path (downloaded book, local PDF/CBR, OPDS without PSE): MuPDF renders each page
     * via the shared [RenderedPageStore], exposed as a list of [RenderedPageImage] so the reader
     * host can dispatch paged/comic/webtoon on the resolved [ImageReaderMode] — the same as a streamed
     * book. [source] may be null for a purely local/offline download (progress then starts at 0).
     */
    private suspend fun loadRendered(source: BrowsableSource?) {
        resolveSeriesMeta(source)
        val ext = ".${format.name.lowercase()}"
        val pageCount = renderedPages.prepare(routeSourceId, bookId, ext)
        val startPage = runCatching {
            (source as? SyncingSource)?.pullProgress(bookId)
                ?.let { (it.page - 1).coerceIn(0, pageCount - 1) }
        }.getOrNull() ?: 0
        _currentPage.value = startPage
        _content.value = ReaderContent.Pages(
            pages = (0 until pageCount).map { RenderedPageImage(routeSourceId, bookId, it, ext) },
            initialPage = startPage,
        )
    }

    /**
     * Builds the seamless, chapter-spanning webtoon strip from a SINGLE
     * `books(seriesId)` call: the page refs are built deterministically from each
     * chapter's page count (no per-chapter request!), and the LazyColumn/Coil only
     * loads the images once they become visible. This avoids a load storm for series
     * with many chapters.
     */
    private suspend fun loadWebtoonStrip(source: BrowsableSource) {
        val seriesId = withContext(Dispatchers.IO) { source.seriesIdOf(bookId) }
        val books = withContext(Dispatchers.IO) { source.books(seriesId) }
        val localStart = runCatching { (source as? SyncingSource)?.pullProgress(bookId) }
            .getOrNull()
            ?.let { it.page - 1 }
            ?: 0

        // Pure strip planning (index ↔ chapter/page, flat page list, global start) —
        // in the pure, unit-tested [buildWebtoonStrip]. Here only the I/O + the mapping to SourceImage.
        val plan = buildWebtoonStrip(
            chapters = books.map { WebtoonChapter(it.remoteId, it.pageCount) },
            openedBookRemoteId = bookId,
            localStartPage = localStart,
        )
        val flat = plan.pages.map { SourceImage(source.id, it.bookRemoteId, it.pageNumber) }

        _currentPage.value = plan.initialGlobalIndex
        _content.value = ReaderContent.Webtoon(
            pages = flat,
            initialPage = plan.initialGlobalIndex,
            strip = plan.strip,
        )
    }

    private fun collectButtonEvents() = viewModelScope.launch {
        bus.events.collect { event ->
            // In comic mode the ComicReaderViewModel handles the buttons.
            if (viewerMode.value == ImageReaderMode.COMIC) return@collect
            // In webtoon mode the WebtoonReaderViewModel handles the buttons (frame jumps,
            // not page indices) — don't additionally flip pages here.
            if (viewerMode.value == ImageReaderMode.WEBTOON) return@collect
            val current = _currentPage.value
            val pageCount = when (val c = _content.value) {
                is ReaderContent.Pages -> c.pages.size
                is ReaderContent.Webtoon -> c.pages.size
                else -> return@collect
            }
            // At the edge (first/last slot — spread-aware, reported by the screen), a
            // forward/backward attempt is a book change or a notice, not a page.
            if (event.button == HardwareButton.PAGE_NEXT && atEnd) {
                requestNextAtEnd()
                return@collect
            }
            if (event.button == HardwareButton.PAGE_PREV && atStart) {
                requestPreviousAtStart()
                return@collect
            }
            val next = when (event.button) {
                HardwareButton.PAGE_NEXT -> (current + 1).coerceAtMost(pageCount - 1)
                HardwareButton.PAGE_PREV -> (current - 1).coerceAtLeast(0)
            }
            if (next != current) {
                _currentPage.value = next
                _requestedPage.value = next
            }
        }
    }

    fun onPageSettled(page: Int) {
        val index = page
        _currentPage.value = index
        // No auto-advance on settle: merely reaching the last page does not switch the
        // book — only a forward attempt at the edge (requestNextAtEnd) does (#18).
        // If a settle lands on the remembered page (e.g. manually flipped back via tap zone
        // or hardware button), the "Back to…" affordance is obsolete — clear the memory,
        // otherwise the footer shows a dead button while the user is already there.
        if (index == _previousPage.value) _previousPage.value = null
        // In the webtoon strip the global index is mapped to chapter + page
        // so that progress is pushed for the correct chapter.
        when (val c = _content.value) {
            is ReaderContent.Webtoon -> {
                if (c.strip.totalPages == 0) return
                val pos = c.strip.locate(index)
                val chapterPages = c.strip.chapters[pos.chapterIndex].pageCount
                pushProgress(pos.bookRemoteId, page = pos.pageInChapter + 1, totalPages = chapterPages)
                // No auto-advance in webtoon: the strip flows seamlessly into the next book
                // (chapter boundary ≠ book end), and without resolveSeriesMeta _nextBook would be null anyway.
            }
            is ReaderContent.Pages -> pushProgress(bookId, page = index + 1, totalPages = c.pages.size)
            else -> Unit
        }
    }

    /**
     * Forward attempt on the last page / in the last spread (tap zone, swipe or button):
     * switches to the next book of the series if auto-advance is active; without a next
     * book a notice is emitted (#18). Never triggered by merely settling on the last page.
     */
    fun requestNextAtEnd() {
        val next = _nextBook.value
        if (next == null) {
            _notice.tryEmit(ReaderNotice.NO_NEXT_BOOK)
            return
        }
        if (autoAdvance.value) _advanceToNext.tryEmit(next)
    }

    /** Backward attempt on the first page: switches to the previous book, otherwise a notice. */
    fun requestPreviousAtStart() {
        val prev = _previousBook.value
        if (prev == null) {
            _notice.tryEmit(ReaderNotice.NO_PREVIOUS_BOOK)
            return
        }
        _goToPrevious.tryEmit(prev)
    }

    /** Set by the MangaReaderScreen: the current slot is the first or the last one. */
    fun updateEdgeState(atStart: Boolean, atEnd: Boolean) {
        this.atStart = atStart
        this.atEnd = atEnd
    }

    private fun pushProgress(targetBookId: String, page: Int, totalPages: Int) {
        viewModelScope.launch {
            val source = active.get(routeSourceId) as? SyncingSource ?: return@launch
            runCatching {
                source.pushProgress(
                    targetBookId,
                    ReadProgress(
                        bookId = 0,
                        page = page,
                        totalPages = totalPages,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    /** Scrubber jump (#26): remembers the starting position and jumps. */
    fun jumpToPage(page: Int, pageCount: Int) {
        val target = page.coerceIn(0, pageCount - 1)
        if (target != _currentPage.value) {
            // Only the first jump of a sequence remembers the starting page — repeated
            // jumps do not overwrite it. Only returning to the remembered page
            // (onPageSettled / restorePreviousPage) frees the memory for the next sequence.
            if (_previousPage.value == null) _previousPage.value = _currentPage.value
            navigateTo(target)
        }
    }

    /** Kindle-style "Back to…": return to the remembered position (#26). */
    fun restorePreviousPage(pageCount: Int) {
        val prev = _previousPage.value ?: return
        _previousPage.value = null
        navigateTo(prev.coerceIn(0, pageCount - 1))
    }

    /** Tap-zone navigation: navigate to a page (the pager observes requestedPage). */
    fun navigateTo(page: Int) {
        if (page != _currentPage.value) {
            _currentPage.value = page
            _requestedPage.value = page
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Whole-file render path: free the cached MuPDF document for this book. Runs on the app
        // scope (not viewModelScope, which is already cancelled here); the store also self-evicts
        // when a different book is opened, so this is just timely cleanup.
        appScope.launch { renderedPages.release(routeSourceId, bookId) }
    }
}
