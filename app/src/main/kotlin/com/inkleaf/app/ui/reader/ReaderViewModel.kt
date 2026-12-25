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
    // Reader startet im Vollbild; das Overlay erscheint erst auf Tipp.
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

    /** Quelle dieses Werks (Naht A) — aus der Navigation, nicht „die erste/aktive". */
    private val routeSourceId: Long = checkNotNull(savedStateHandle["sourceId"])

    /** Route-scoped identity, identical for every reader of this book (used by stats tracking). */
    val bookRemoteId: String get() = bookId
    val sourceId: Long get() = routeSourceId

    private val format: BookFormat = runCatching {
        BookFormat.valueOf(savedStateHandle.get<String>("format") ?: "CBZ")
    }.getOrDefault(BookFormat.CBZ)

    /** Wenn true, lokalen Download ignorieren und immer streamen. */
    private val forceStream: Boolean = savedStateHandle.get<Boolean>("stream") ?: false

    private val initialViewerMode: ViewerMode = runCatching {
        ViewerMode.valueOf(savedStateHandle.get<String>("viewerMode") ?: "PAGED")
    }.getOrDefault(ViewerMode.PAGED)

    /** Der Nicht-Webtoon-Modus, in dem geöffnet wurde (PAGED oder COMIC); Ziel beim Zurück-Togglen. */
    private val pagedFamilyMode: ViewerMode =
        if (initialViewerMode == ViewerMode.WEBTOON) ViewerMode.PAGED else initialViewerMode

    private val _content = MutableStateFlow<ReaderContent>(ReaderContent.Loading)
    val content: StateFlow<ReaderContent> = _content.asStateFlow()

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    /** Overlay-Sichtbarkeit als eigener Flow für das geteilte [ReaderScaffold]. */
    override val chromeVisible: StateFlow<Boolean> = _uiState
        .map { it.chromeVisible }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _uiState.value.chromeVisible)

    /** Von Buttons angeforderte Seite; Pager beobachtet dies und scrollt. */
    private val _requestedPage = MutableStateFlow(-1)
    val requestedPage: StateFlow<Int> = _requestedPage.asStateFlow()

    private val _currentPage = MutableStateFlow(0)

    private val _previousPage = MutableStateFlow<Int?>(null)
    /** Position vor dem letzten Sprung via Scrubber (Kindle-"Zurück zu…", #26). */
    val previousPage: StateFlow<Int?> = _previousPage.asStateFlow()

    private val _readingDirection = MutableStateFlow<ReadingDirection?>(null)
    /** Leserichtung der Serie (RTL für Manga) — treibt reverseLayout und Tap-Zonen. */
    val readingDirection: StateFlow<ReadingDirection?> = _readingDirection.asStateFlow()

    private val _nextBook = MutableStateFlow<Book?>(null)
    /** Nächstes Buch der Serie (nach der Reihenfolge von books(seriesId)) — für Auto-Advance am Ende. */
    val nextBook: StateFlow<Book?> = _nextBook.asStateFlow()

    private val _previousBook = MutableStateFlow<Book?>(null)
    /** Vorheriges Buch der Serie — für „previous auf der ersten Seite". */
    val previousBook: StateFlow<Book?> = _previousBook.asStateFlow()

    /** Einmaliges Event: zum nächsten Buch wechseln (Auto-Advance am Buchende). */
    private val _advanceToNext = MutableSharedFlow<Book>(extraBufferCapacity = 1)
    val advanceToNext: SharedFlow<Book> = _advanceToNext.asSharedFlow()

    /** Einmaliges Event: zum vorherigen Buch wechseln (previous auf der ersten Seite). */
    private val _goToPrevious = MutableSharedFlow<Book>(extraBufferCapacity = 1)
    val goToPrevious: SharedFlow<Book> = _goToPrevious.asSharedFlow()

    /** Warnung an den Reader-Host (z. B. „kein nächstes Buch" an der letzten Seite). */
    private val _notice = MutableSharedFlow<ReaderNotice>(extraBufferCapacity = 1)
    val notice: SharedFlow<ReaderNotice> = _notice.asSharedFlow()

    val autoAdvance: StateFlow<Boolean> = settings.readerAutoAdvance
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Slot-Kanten des Pagers, vom PagedReaderScreen gemeldet (Spread-Aufteilung kennt nur der Screen). */
    private var atStart = false
    private var atEnd = false

    val viewerMode = MutableStateFlow(initialViewerMode)

    /** Spread mode in the PAGED reader: "OFF" | "AUTO" | "ON". */
    val pagedSpreadMode: StateFlow<String> = settings.pagedSpreadMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, "AUTO")

    /** true = cover (page 0) stands alone, pairing starts at page 1. */
    val pagedSpreadOffset: StateFlow<Boolean> = settings.pagedSpreadOffset
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Session override for the paged spread mode: "OFF" | "AUTO" | "ON" (null = global mode applies). */
    private val _spreadModeOverride = MutableStateFlow<String?>(null)
    val spreadModeOverride: StateFlow<String?> = _spreadModeOverride.asStateFlow()

    /**
     * Cycles the session spread mode OFF → AUTO → ON → OFF.
     * [currentEffective] is passed by the screen, which knows the orientation: in AUTO
     * mode spreads are only active in landscape, so deriving the current mode here from
     * `pagedSpreadMode` alone would misplace the first tap in portrait (AUTO must
     * advance to ON, not toggle a boolean).
     */
    fun cycleSpreadMode(currentEffective: String) {
        val order = listOf("OFF", "AUTO", "ON")
        val current = _spreadModeOverride.value ?: currentEffective
        _spreadModeOverride.value = order[(order.indexOf(current).coerceAtLeast(0) + 1) % order.size]
    }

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

    /** App-weiter Anzeige-Modus (EINK/SMARTPHONE) für den Reader. */
    val displayMode: StateFlow<DisplayMode> = settings.displayMode
        .map { runCatching { DisplayMode.valueOf(it) }.getOrDefault(DisplayMode.EINK) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DisplayMode.EINK)

    /**
     * Frame-Sprünge im Webtoon-Modus (Hardware-/Lautstärke-Tasten): +1 = vorwärts,
     * -1 = rückwärts. Der WebtoonReaderScreen scrollt darauf um ~1 Bildschirmhöhe.
     */
    private val _frameStep = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val frameStep: SharedFlow<Int> = _frameStep.asSharedFlow()

    /**
     * Schaltet den **Anzeige**-Modus paged⟷webtoon (bzw. comic⟷webtoon) auf demselben bereits
     * geladenen [ReaderContent] um — kein Neuladen, nur ein anderes Layout über dieselbe
     * `pages`-Liste. Dieser Toggle bleibt **bewusst** in diesem VM (kein Zwei-VM-Split): beide
     * Layouts teilen `_currentPage` (Scroll-/Seitenposition über den Wechsel hinweg) und [frameStep].
     * Ein separates `WebtoonReaderViewModel` müsste diesen geteilten Zustand entweder duplizieren,
     * die Position beim Toggle verlieren oder den Inhalt neu laden (Lade-Sturm + Verhaltensänderung).
     * Die genuin webtoon-spezifische *Lade-Logik* ist stattdessen in den puren [buildWebtoonStrip]
     * ausgelagert und einzeln getestet.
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
            // EPUB läuft über den Roman-Reader (crengine-Reflow): nur den Modus
            // signalisieren, die Bytes lädt der NovelReaderViewModel selbst über
            // denselben Mechanismus (lokaler Download oder Stream). Kein MuPDF.
            if (format == BookFormat.EPUB) {
                // Kein resolveSeriesMeta im Novel-Modus: _readingDirection liest nur der
                // PagedReaderScreen und _nextBook/advanceToNext sind nur aus dem
                // ReaderContent.Pages-Zweig von onPageSettled erreichbar — hier wären die
                // drei Source-Requests (seriesIdOf/seriesDetail/books) pro Open vergeudet.
                _content.value = ReaderContent.Novel
                return@launch
            }

            // Zuerst prüfen ob lokal vorhanden — außer wenn forceStream gesetzt ist.
            // Lokaler Download = whole-file → MuPDF-Render, unabhängig vom Modus.
            if (!forceStream && downloadRepository.get(bookId) != null) {
                val src = active.get(routeSourceId)
                resolveRtl(src)
                loadRendered(src)
                return@launch
            }

            // Kein lokaler Download (oder forceStream) → Stream über die Quelle dieses Werks.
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
                    // → render whole file via MuPDF. loadRendered löst die Serien-Meta selbst
                    // auf — hier nicht nochmal, sonst doppelte Netzwerk-Fetches.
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
     * Liest Serien-Metadaten (Leserichtung) und das nächste Buch der Serie —
     * failed nicht den Reader, wenn die Quelle das nicht kann.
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
     * host can dispatch paged/comic/webtoon on the resolved [ViewerMode] — the same as a streamed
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
     * Baut den nahtlosen, kapitelübergreifenden Webtoon-Strip aus EINEM
     * `books(seriesId)`-Call: Die Seiten-Refs werden deterministisch aus der
     * Seitenzahl jedes Kapitels gebaut (kein Pro-Kapitel-Request!), die Bilder
     * lädt die LazyColumn/Coil erst beim Sichtbarwerden. So entsteht kein
     * Lade-Sturm bei Serien mit vielen Kapiteln.
     */
    private suspend fun loadWebtoonStrip(source: BrowsableSource) {
        val seriesId = withContext(Dispatchers.IO) { source.seriesIdOf(bookId) }
        val books = withContext(Dispatchers.IO) { source.books(seriesId) }
        val localStart = runCatching { (source as? SyncingSource)?.pullProgress(bookId) }
            .getOrNull()
            ?.let { it.page - 1 }
            ?: 0

        // Reine Strip-Planung (Index ↔ Kapitel/Seite, flache Seiten-Liste, globaler Start) —
        // im pur-getesteten [buildWebtoonStrip]. Hier nur das I/O + das Mapping auf SourceImage.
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
            // Im Comic-Modus übernimmt der ComicReaderViewModel die Tasten.
            if (viewerMode.value == ViewerMode.COMIC) return@collect
            // Im Webtoon-Modus bedeutet eine Taste einen Frame-Sprung (Pixel-Scroll),
            // nicht einen Seitenindex.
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
            // An der Kante (erster/letzter Slot — spread-aware vom Screen gemeldet) ist ein
            // Vorwärts-/Rückwärts-Versuch ein Buch-Wechsel bzw. eine Warnung, keine Seite.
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
        // Kein Auto-Advance beim Setteln: das bloße Erreichen der letzten Seite wechselt nicht
        // das Buch — erst ein Vorwärts-Versuch an der Kante (requestNextAtEnd) (#18).
        // Landet ein Settle auf der gemerkten Seite (z. B. manuell per Tap-Zone/Hardware-Taste
        // zurückgeblättert), ist die „Zurück zu…"-Affordanz hinfällig — Speicher löschen,
        // sonst zeigt der Footer eine tote Schaltfläche, während der Nutzer schon dort ist.
        if (index == _previousPage.value) _previousPage.value = null
        // Im Webtoon-Strip wird der globale Index auf Kapitel + Seite abgebildet,
        // damit der Fortschritt für das richtige Kapitel gepusht wird.
        when (val c = _content.value) {
            is ReaderContent.Webtoon -> {
                if (c.strip.totalPages == 0) return
                val pos = c.strip.locate(index)
                val chapterPages = c.strip.chapters[pos.chapterIndex].pageCount
                pushProgress(pos.bookRemoteId, page = pos.pageInChapter + 1, totalPages = chapterPages)
                // Kein Auto-Advance im Webtoon: der Strip läuft nahtlos ins nächste Buch
                // (Kapitelgrenze ≠ Buchende), und ohne resolveSeriesMeta wäre _nextBook ohnehin null.
            }
            is ReaderContent.Pages -> pushProgress(bookId, page = index + 1, totalPages = c.pages.size)
            else -> Unit
        }
    }

    /**
     * Vorwärts-Versuch an der letzten Seite / im letzten Spread (Tap-Zone, Swipe oder Taste):
     * wechselt ins nächste Buch der Serie, wenn Auto-Advance aktiv ist; ohne nächstes Buch
     * kommt eine Warnung (#18). Wird nie durch das bloße Setteln der letzten Seite ausgelöst.
     */
    fun requestNextAtEnd() {
        val next = _nextBook.value
        if (next == null) {
            _notice.tryEmit(ReaderNotice.NO_NEXT_BOOK)
            return
        }
        if (autoAdvance.value) _advanceToNext.tryEmit(next)
    }

    /** Rückwärts-Versuch an der ersten Seite: wechselt ins vorherige Buch, sonst Warnung. */
    fun requestPreviousAtStart() {
        val prev = _previousBook.value
        if (prev == null) {
            _notice.tryEmit(ReaderNotice.NO_PREVIOUS_BOOK)
            return
        }
        _goToPrevious.tryEmit(prev)
    }

    /** Vom PagedReaderScreen gesetzt: der aktuelle Slot ist der erste bzw. letzte. */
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

    /** Scrubber-Sprung (#26): merkt sich die Ausgangsposition und springt. */
    fun jumpToPage(page: Int, pageCount: Int) {
        val target = page.coerceIn(0, pageCount - 1)
        if (target != _currentPage.value) {
            // Nur der erste Sprung einer Sequenz merkt sich die Ausgangsseite — wiederholte
            // Sprünge überschreiben sie nicht. Erst das Zurückkehren auf die gemerkte Seite
            // (onPageSettled / restorePreviousPage) gibt den Speicher für die nächste Sequenz frei.
            if (_previousPage.value == null) _previousPage.value = _currentPage.value
            navigateTo(target)
        }
    }

    /** Kindle-"Zurück zu…": zurück zur gemerkten Position (#26). */
    fun restorePreviousPage(pageCount: Int) {
        val prev = _previousPage.value ?: return
        _previousPage.value = null
        navigateTo(prev.coerceIn(0, pageCount - 1))
    }

    /** Tap-Zonen-Navigation: Seite ansteuern (Pager beobachtet requestedPage). */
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
