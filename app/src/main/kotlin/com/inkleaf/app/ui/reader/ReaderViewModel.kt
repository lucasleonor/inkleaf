package com.inkleaf.app.ui.reader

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

data class ReaderUiState(
    // Reader starts in Fullscreen; the Overlay appears only on Tip.
    val chromeVisible: Boolean = false,
)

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
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel(), Viewer {

    private val resolveShelfContentType = ResolveShelfContentType()

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    /** Source this Work (Seam A)  -  out the Navigation, not "the first/active". */
    private val routeSourceId: Long = checkNotNull(savedStateHandle["sourceId"])

    /** Route-scoped identity, identical for every reader of this book (used by stats tracking). */
    val bookRemoteId: String get() = bookId
    val sourceId: Long get() = routeSourceId

    private val format: BookFormat = runCatching {
        BookFormat.valueOf(savedStateHandle.get<String>("format") ?: "CBZ")
    }.getOrDefault(BookFormat.CBZ)

    /** If true, local Download ignore and always stream. */
    private val forceStream: Boolean = savedStateHandle.get<Boolean>("stream") ?: false

    private val initialViewerMode: ViewerMode = runCatching {
        ViewerMode.valueOf(savedStateHandle.get<String>("viewerMode") ?: "PAGED")
    }.getOrDefault(ViewerMode.PAGED)

    /** The Not-Webtoon-Mode, in the opened was (PAGED or COMIC); Target at Back-Toggling. */
    private val pagedFamilyMode: ViewerMode =
        if (initialViewerMode == ViewerMode.WEBTOON) ViewerMode.PAGED else initialViewerMode

    private val _content = MutableStateFlow<ReaderContent>(ReaderContent.Loading)
    val content: StateFlow<ReaderContent> = _content.asStateFlow()

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    /** Overlay-Visibility as own Flow for the shared [ReaderScaffold]. */
    override val chromeVisible: StateFlow<Boolean> = _uiState
        .map { it.chromeVisible }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _uiState.value.chromeVisible)

    /** From Buttons requested Page; Pager observed dies and scrolls. */
    private val _requestedPage = MutableStateFlow(-1)
    val requestedPage: StateFlow<Int> = _requestedPage.asStateFlow()

    private val _currentPage = MutableStateFlow(0)

    private val _previousPage = MutableStateFlow<Int?>(null)
    /** Position before the last Sprung via Scrubber (Kindle-"Back to…", #26). */
    val previousPage: StateFlow<Int?> = _previousPage.asStateFlow()

    private val _readingDirection = MutableStateFlow<ReadingDirection?>(null)
    /** Reading the Series (RTL for Manga)  -  drives reverseLayout and Tap-Zones. */
    val readingDirection: StateFlow<ReadingDirection?> = _readingDirection.asStateFlow()

    private val _nextBook = MutableStateFlow<Book?>(null)
    /** Next Book the Series (after the Order from books(seriesId))  -  for Auto-Advance am Ende. */
    val nextBook: StateFlow<Book?> = _nextBook.asStateFlow()

    private val _previousBook = MutableStateFlow<Book?>(null)
    /** Previous Book the Series  -  for "previous on the first Page". */
    val previousBook: StateFlow<Book?> = _previousBook.asStateFlow()

    /** One-time Event: to next Book switch (Auto-Advance am End). */
    private val _advanceToNext = MutableSharedFlow<Book>(extraBufferCapacity = 1)
    val advanceToNext: SharedFlow<Book> = _advanceToNext.asSharedFlow()

    /** One-time Event: to previous Book switch (previous on the first Page). */
    private val _goToPrevious = MutableSharedFlow<Book>(extraBufferCapacity = 1)
    val goToPrevious: SharedFlow<Book> = _goToPrevious.asSharedFlow()

    /** Warning to the Reader-Host (e.g. "no next Book" to the last Page). */
    private val _notice = MutableSharedFlow<ReaderNotice>(extraBufferCapacity = 1)
    val notice: SharedFlow<ReaderNotice> = _notice.asSharedFlow()

    val autoAdvance: StateFlow<Boolean> = settings.readerAutoAdvance
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Slot-Kanten the Pagers, from PagedReaderScreen reported (Spread-Split knows only the Screen). */
    private var atStart = false
    private var atEnd = false

    val viewerMode = MutableStateFlow(initialViewerMode)

    /** Spread mode in the PAGED reader: "OFF" | "AUTO" | "ON". */
    val pagedSpreadMode: StateFlow<String> = settings.pagedSpreadMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, "AUTO")

    /** true = cover (page 0) stands alone, pairing starts at page 1. */
    val pagedSpreadOffset: StateFlow<Boolean> = settings.pagedSpreadOffset
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Session override for spreads in the reader (null = global mode applies). */
    private val _spreadOverride = MutableStateFlow<Boolean?>(null)
    val spreadOverride: StateFlow<Boolean?> = _spreadOverride.asStateFlow()

    /**
     * Toggles the session override relative to the currently effective spread state.
     * [currentEffective] is passed by the screen, which knows the orientation: in AUTO
     * mode spreads are only active in landscape, so deriving the default here from
     * `pagedSpreadMode != "OFF"` would invert the first tap in portrait.
     */
    fun toggleSpreadOverride(currentEffective: Boolean) {
        _spreadOverride.value = !(_spreadOverride.value ?: currentEffective)
    }

    /** RTL for this title: drives reverseLayout, tap zones and spread order in the paged reader. */
    private val _isRtl = MutableStateFlow(false)
    val isRtl: StateFlow<Boolean> = _isRtl.asStateFlow()

    /**
     * Explicit series metadata wins: RTL (and VERTICAL, which also reads right-to-left in a
     * paged viewer) → true, LTR/WEBTOON → false. When the source reports no direction (#20),
     * a MANGA content type defaults to RTL  -  resolved with the same priority as the series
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

    /** App-further Display-Mode (EINK/SMARTPHONE) for the Reader. */
    val displayMode: StateFlow<DisplayMode> = settings.displayMode
        .map { runCatching { DisplayMode.valueOf(it) }.getOrDefault(DisplayMode.EINK) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DisplayMode.EINK)

    /**
     * Frame-Jumps in Webtoon-Mode (Hardware-/Volume-Tasten): +1 = forward,
     * -1 = backward. The WebtoonReaderScreen scrolls on to ~1 Screen.
     */
    private val _frameStep = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val frameStep: SharedFlow<Int> = _frameStep.asSharedFlow()

    /**
     * Switches the **Display**-Mode paged⟷webtoon (or comic⟷webtoon) on same already
     * loaded [ReaderContent] to  -  no Reload, only a other Layout over same
     * `pages`-List. This Toggle remains **aware** in to VM (no Two-VM-Split): both
     * Layouts share `_currentPage` (Scroll-/Page over the Switch away) and [frameStep].
     * A separates `WebtoonReaderViewModel` would this shared State either duplicate,
     * the Position at Toggle lose or the Content new load (Lade-Storm + Behavior).
     * The genuine webtoon-specific *loading logic* is instead in the pure [buildWebtoonStrip]
     * outsourced and individual tested.
     */
    fun toggleViewerMode() {
        viewerMode.value = if (viewerMode.value == ViewerMode.WEBTOON) pagedFamilyMode else ViewerMode.WEBTOON
    }

    init {
        loadBook()
        collectButtonEvents()
        screenSaverScheduler.schedule(routeSourceId, bookId, initialViewerMode, format)
    }

    private fun loadBook() = viewModelScope.launch {
        runCatching {
            // EPUB runs over the Roman-Reader (crengine-Reflow): only the Mode
            // signal, the Bytes loads the NovelReaderViewModel itself over
            // same Mechanism (local Download or Stream). No MuPDF.
            if (format == BookFormat.EPUB) {
                // No resolveSeriesMeta in Novel-Mode: _readingDirection liest only the
                // PagedReaderScreen and _nextBook/advanceToNext are only out the
                // ReaderContent.Pages-Zweig from onPageSettled reachable  -  here would the
                // three Source-Requests (seriesIdOf/seriesDetail/books) per Open wasted.
                _content.value = ReaderContent.Novel
                return@launch
            }

            // First check whether local present  -  except if forceStream is set.
            // Local Download = whole-file → MuPDF-Render, independent from Mode.
            if (!forceStream && downloadRepository.get(bookId) != null) {
                val src = active.get(routeSourceId)
                resolveRtl(src)
                loadRendered(src)
                return@launch
            }

            // No local Download (or forceStream) → Stream over the Source this Work.
            val source = active.get(routeSourceId)
            resolveRtl(source)
            if (source == null) {
                _content.value = ReaderContent.Error(UiError(ErrorKind.NO_CONNECTION, ""))
                return@launch
            }

            if (initialViewerMode == ViewerMode.WEBTOON) {
                loadWebtoonStrip(source)
            } else {
                val pages = source.pages(bookId)
                if (pages.isEmpty()) {
                    // Source cannot stream pages (OPDS without PSE, LocalSource PDF/CBR)
                    // → render whole file via MuPDF. loadRendered triggers the Series-Meta itself
                    // on  -  here not again, otherwise duplicate Network-Fetches.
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
     * Liest Series-Metadata (Reading) and the next Book the Series  - 
     * failed not the Reader, if the Source the not can.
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
     * host can dispatch paged/comic/webtoon on the resolved [ViewerMode]  -  the same as a streamed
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
     * Builds the seamless, cross-chapter Webtoon-Strip out A
     * `books(seriesId)`-Call: The Pages-Refs are deterministic out the
     * Page each Chapter built (no Per-Chapter-Request!), the Bilder
     * loads the LazyColumn/Coil only at Becoming. So arises no
     * Lade-Storm at Series with many Chapters.
     */
    private suspend fun loadWebtoonStrip(source: BrowsableSource) {
        val seriesId = withContext(Dispatchers.IO) { source.seriesIdOf(bookId) }
        val books = withContext(Dispatchers.IO) { source.books(seriesId) }
        val localStart = runCatching { (source as? SyncingSource)?.pullProgress(bookId) }
            .getOrNull()
            ?.let { it.page - 1 }
            ?: 0

        // Pure Strip-Planning (Index ↔ Chapter/Page, flat Pages-List, global Start)  - 
        // in pur-tested [buildWebtoonStrip]. Here only the I/O + the Mapping on SourceImage.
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
            // In Comic-Mode takes the ComicReaderViewModel the Tasten.
            if (viewerMode.value == ViewerMode.COMIC) return@collect
            // In Webtoon-Mode means a Taste a Frame-Sprung (Pixel-Scroll),
            // not a Page.
            if (viewerMode.value == ViewerMode.WEBTOON) {
                val dir = when (event.button) {
                    HardwareButton.PAGE_NEXT -> 1
                    HardwareButton.PAGE_PREV -> -1
                }
                _frameStep.tryEmit(dir)
                return@collect
            }
            val current = _currentPage.value
            val pageCount = when (val c = _content.value) {
                is ReaderContent.Pages -> c.pages.size
                is ReaderContent.Webtoon -> c.pages.size
                else -> return@collect
            }
            // At the edge (first/last slot  -  spread-aware, reported by the screen) is a
            // Forward-/Backward-Attempt a Book-Switch or a Warning, no Page.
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

    override fun onPageSettled(page: Int) {
        val index = page
        _currentPage.value = index
        // No Auto-Advance at Settles: the mere Reach the last Page switches not
        // the Book  -  only a Forward-Attempt to the Edge (requestNextAtEnd) (#18).
        // Lands a Settle on the remembered Page (e.g. manual per Tap-Zone/Hardware-Taste
        // paged), the "Back to…"-affordance is invalid  -  clear the stored value,
        // otherwise the footer shows a dead button while the user is already there.
        if (index == _previousPage.value) _previousPage.value = null
        // In Webtoon-Strip becomes the global Index on Chapter + Page depicted,
        // so the Progress for the right Chapter pushed becomes.
        when (val c = _content.value) {
            is ReaderContent.Webtoon -> {
                if (c.strip.totalPages == 0) return
                val pos = c.strip.locate(index)
                val chapterPages = c.strip.chapters[pos.chapterIndex].pageCount
                pushProgress(pos.bookRemoteId, page = pos.pageInChapter + 1, totalPages = chapterPages)
                // No Auto-Advance in Webtoon: the Strip runs seamless into next Book
                // (Chapter ≠ End), and without resolveSeriesMeta would _nextBook anyway null.
            }
            is ReaderContent.Pages -> pushProgress(bookId, page = index + 1, totalPages = c.pages.size)
            else -> Unit
        }
    }

    /**
     * Forward-Attempt to the last Page / in last Spread (Tap-Zone, Swipe or Taste):
     * switches to the next book of the series if Auto-Advance is active; without a next book
     * comes a Warning (#18). Becomes never through the mere Settles the last Page triggered.
     */
    fun requestNextAtEnd() {
        val next = _nextBook.value
        if (next == null) {
            _notice.tryEmit(ReaderNotice.NO_NEXT_BOOK)
            return
        }
        if (autoAdvance.value) _advanceToNext.tryEmit(next)
    }

    /** Backward-Attempt to the first Page: switches into previous Book, otherwise Warning. */
    fun requestPreviousAtStart() {
        val prev = _previousBook.value
        if (prev == null) {
            _notice.tryEmit(ReaderNotice.NO_PREVIOUS_BOOK)
            return
        }
        _goToPrevious.tryEmit(prev)
    }

    /** Set by PagedReaderScreen: the current slot is the first or last. */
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

    /** Scrubber-Sprung (#26): notes itself the Start and jumps. */
    fun jumpToPage(page: Int, pageCount: Int) {
        val target = page.coerceIn(0, pageCount - 1)
        if (target != _currentPage.value) {
            // Only the first Sprung a Sequence notes itself the Start  -  repeated
            // Jumps overwrite they not. Only the Return on the remembered Page
            // (onPageSettled / restorePreviousPage) there the Speicher for the next Sequence free.
            if (_previousPage.value == null) _previousPage.value = _currentPage.value
            navigateTo(target)
        }
    }

    /** Kindle-"Back to…": back to remembered Position (#26). */
    fun restorePreviousPage(pageCount: Int) {
        val prev = _previousPage.value ?: return
        _previousPage.value = null
        navigateTo(prev.coerceIn(0, pageCount - 1))
    }

    /** Tap-Zones-Navigation: Page control (Pager observed requestedPage). */
    override fun navigateTo(page: Int) {
        if (page != _currentPage.value) {
            _currentPage.value = page
            _requestedPage.value = page
        }
    }

    override fun toggleChrome() {
        _uiState.value = _uiState.value.copy(chromeVisible = !_uiState.value.chromeVisible)
    }

    override fun onCleared() {
        super.onCleared()
        // Whole-file render path: free the cached MuPDF document for this book. Runs on the app
        // scope (not viewModelScope, which is already cancelled here); the store also self-evicts
        // when a different book is opened, so this is just timely cleanup.
        appScope.launch { renderedPages.release(routeSourceId, bookId) }
    }
}
