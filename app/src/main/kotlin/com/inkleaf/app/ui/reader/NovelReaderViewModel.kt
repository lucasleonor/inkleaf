package com.inkleaf.app.ui.reader

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.PluginCatalog
import com.inkleaf.app.di.ApplicationScope
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.app.ui.common.UiError
import com.inkleaf.app.ui.common.uiErrorOf
import com.inkleaf.domain.eink.HardwareButton
import com.inkleaf.domain.model.BookmarkMarkerStyle
import com.inkleaf.domain.model.NovelBookmark
import com.inkleaf.domain.render.Chapter
import com.inkleaf.domain.render.Hyphenation
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.render.NovelSettings
import com.inkleaf.domain.render.ReflowConfig
import com.inkleaf.domain.render.ReflowableDocument
import com.inkleaf.domain.render.ReflowableDocumentFactory
import com.inkleaf.domain.render.IntRect
import com.inkleaf.domain.render.SearchHit
import com.inkleaf.domain.render.resolveHyphenationLang
import com.inkleaf.domain.render.WordHit
import com.inkleaf.domain.repository.NovelBookmarkRepository
import com.inkleaf.domain.repository.NovelProgressRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.usecase.ToggleResult
import com.inkleaf.domain.usecase.toggleBookmark
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** State the Roman-Readers: reflowte Pages to current Viewport-Size. */
data class NovelUiState(
    val loading: Boolean = true,
    val error: UiError? = null,
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val chromeVisible: Boolean = false,
    /**
     * Counter, the at **each** completed Re-Layout (Typography-Change)
     * increases becomes. The Screen keys the Pages-Render additional hereof, so
     * after a Re-Layout a fresh Bitmap rendered becomes  -  also if the
     * Page unchanged remains. Otherwise drew Compose the old (in Cache
     * deleted) Bitmap-Reference further.
     */
    val layoutGeneration: Int = 0,
)

/**
 * Roman-Reader-ViewModel (ViewerType.NOVEL): opens the EPUB over the
 * crengine-Reflow-Engine (Seam B) and layers it to Pixel-Size the Viewport
 * to. The Bytes come over same [EpubBytesLoader] how the paged Path
 * (local Download or Stream)  -  no own Fetch.
 *
 * Own ViewModel (analog [ComicReaderViewModel]), the the shared
 * [Viewer]-Contract fulfills and the [ReaderScaffold] feeds. The
 * Hardware-Tasten run over the [HardwareButtonBus] (before/back scroll),
 * exact how in the other Readers.
 */
@HiltViewModel
class NovelReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val documentFactory: ReflowableDocumentFactory,
    private val bytesLoader: EpubBytesLoader,
    private val bus: HardwareButtonBus,
    private val settings: SettingsRepository,
    private val novelProgress: NovelProgressRepository,
    private val bookmarks: NovelBookmarkRepository,
    private val catalog: PluginCatalog,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel(), Viewer {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])
    private val forceStream: Boolean = savedStateHandle.get<Boolean>("stream") ?: false

    /** Source this Work (Seam A)  -  out the Navigation, not "the first/active". */
    private val routeSourceId: Long = checkNotNull(savedStateHandle["sourceId"])

    private val _uiState = MutableStateFlow(NovelUiState())
    val uiState: StateFlow<NovelUiState> = _uiState.asStateFlow()

    /** EPUB content language read once after open()  -  drives "auto" hyphenation resolution. */
    private val _docLanguage = MutableStateFlow("")

    /**
     * Global Roman-Typography as [ReflowConfig], out the six persisted
     * Settings-Flows over the pure [NovelSettings]-Mapper composed.
     * Single Source of Truth  -  the UI liest here, writes over the Setter.
     *
     * The inner [combine] also takes [_docLanguage] so that when the hyphenation
     * setting is "auto", [resolveHyphenationLang] maps it to the document's language
     * (or "" = off when the language is unsupported or unknown). Explicit settings
     * ("", "de", "en") pass through unchanged.
     */
    val reflowConfig: StateFlow<ReflowConfig> = combine(
        settings.novelFontSizeEm,
        settings.novelLineHeight,
        settings.novelMarginPreset,
        settings.novelFontFamily,
        combine(
            settings.novelTextAlign,
            settings.novelHyphenationLang,
            settings.novelFontWeight,
            _docLanguage,
        ) { align, hyph, weight, docLang ->
            Triple(align, resolveHyphenationLang(hyph, docLang), weight)
        },
    ) { fontSizeEm, lineHeight, marginPreset, fontFamily, alignHyphWeight ->
        NovelSettings(
            fontSizeEm = fontSizeEm,
            lineHeight = lineHeight,
            marginPreset = marginPreset,
            fontFamily = fontFamily,
            textAlign = alignHyphWeight.first,
            hyphenationLang = alignHyphWeight.second,
            fontWeight = alignHyphWeight.third,
        ).toReflowConfig()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ReflowConfig.DEFAULT)

    val availableNovelFonts =
        catalog.allNovelFonts.stateIn(viewModelScope, SharingStarted.Eagerly, NovelFonts.ALL)
    val fontSampleFiles =
        catalog.fontSampleFiles.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Overlay-Visibility as own Flow for the shared [ReaderScaffold]. */
    override val chromeVisible: StateFlow<Boolean> = _uiState
        .map { it.chromeVisible }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _uiState.value.chromeVisible)

    /**
     * Table the opened Romans (flat, depth-marked). Becomes ONCE
     * after the Open/Re-Layout loaded  -  the Anker are layout-independent (Xpointer),
     * also remains the List over Typo-Changes away valid.
     */
    private val _chapters = MutableStateFlow<List<Chapter>>(emptyList())
    val chapters: StateFlow<List<Chapter>> = _chapters.asStateFlow()

    /**
     * Pages-Start je Chapter in **current** Layout: defines the current
     * Chapter out the Page. Must after each Re-Layout new calculated are, because
     * itself the Page the (stable) Anker with the Typography shifts.
     */
    private val _chapterStartPages = MutableStateFlow<List<Int>>(emptyList())

    private val _currentChapterTitle = MutableStateFlow<String?>(null)

    /** Title the Chapter, in the the current Page lies (or `null`, that none). */
    val currentChapterTitle: StateFlow<String?> = _currentChapterTitle.asStateFlow()

    /**
     * Chapter-Start as Fraction 0-1 the Book (Home / last Page) in
     * **current** Layout  -  the Dots on the Progress the Page-Footers.
     */
    val chapterFractions: StateFlow<List<Float>> =
        combine(_chapterStartPages, _uiState) { starts, ui ->
            val last = (ui.pageCount - 1).toFloat()
            if (last <= 0f) emptyList()
            else starts.map { (it / last).coerceIn(0f, 1f) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Work + Author out the EPUB-Metadata  -  for the own Page-Header (links). */
    private val _bookTitle = MutableStateFlow("")
    val bookTitle: StateFlow<String> = _bookTitle.asStateFlow()
    private val _bookAuthor = MutableStateFlow("")
    val bookAuthor: StateFlow<String> = _bookAuthor.asStateFlow()

    /** Reading 0-100 % the current Page  -  for the Status-Footer. */
    val progressPercent: StateFlow<Int> = _uiState
        .map { percentOf(it.currentPage, it.pageCount) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Local-only bookmarks of this work (Seam A, never synced). */
    val bookmarksFlow: StateFlow<List<NovelBookmark>> =
        bookmarks.observe(routeSourceId, bookId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Ephemeral toggle: tapping a word sets/removes its bookmark while on. */
    private val _bookmarkMode = MutableStateFlow(false)
    val bookmarkMode: StateFlow<Boolean> = _bookmarkMode.asStateFlow()
    fun toggleBookmarkMode() { _bookmarkMode.value = !_bookmarkMode.value }

    /**
     * The xpointer last jumped to from the bookmark list. Its on-page marker is drawn extra-thick so
     * that, with several bookmarks on the same page, it is clear which word what opened.
     */
    private val _highlightedBookmark = MutableStateFlow<String?>(null)
    val highlightedBookmark: StateFlow<String?> = _highlightedBookmark.asStateFlow()

    /** How set bookmarks are drawn on the page (persisted setting). */
    val markerStyle: StateFlow<String> =
        settings.bookmarkMarkerStyle
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BookmarkMarkerStyle.UNDERLINE.name)

    private var document: ReflowableDocument? = null
    private val renderCache = mutableMapOf<Int, Bitmap>()
    private val renderMutex = Mutex()

    /**
     * Serialized **every** Access on the native [ReflowableDocument]:
     * the Reflow-Engine is explicit not thread-safe, the Reader touched they but
     * out several `Dispatchers.IO`-Coroutines (Re-Layout, Anker read/set, Search,
     * Chapter-Probe). Without this Lock would e.g. [recomputeChapterStartPages]
     * (Seek-Loop) with [persistProgress] (`currentAnchor`) run and the native
     * State corrupt. All doc-touching Blocks run under this Lock.
     */
    private val documentMutex = Mutex()
    private var opened = false

    /** Last persisted Anker  -  prevents redundant Schreib-/Push-Operations je Page. */
    private var lastSavedAnchor: String? = null

    /** Last on the Document applied Typography  -  prevents a redundant
     *  Re-Layout for the already at Open used Configuration. */
    private var appliedConfig: ReflowConfig? = null

    init {
        collectButtonEvents()
    }

    /**
     * Opens the EPUB for the [viewportWidth]×[viewportHeight] large Viewport and
     * layers it with the global persisted Typography ([reflowConfig]) to.
     * Idempotent: a renewed Call with same Size is a No-Op (the Screen
     * calls it at first Layout on). After runs the Re-Layout-Observation attached.
     */
    fun open(viewportWidth: Int, viewportHeight: Int) {
        if (opened || viewportWidth <= 0 || viewportHeight <= 0) return
        opened = true
        viewModelScope.launch {
            runCatching {
                val bytes = bytesLoader.load(bookId, routeSourceId, forceStream)
                // A coherent Resumption: the local Xpointer is the Truth (exact,
                // Font-/Viewport-independent). Missing it, falls it on the coarse Komga-%-Stand
                // back (cross-device). Anker has ALWAYS Priority before the Share.
                val local = novelProgress.get(routeSourceId, bookId)
                val savedAnchor = local?.anchor?.takeIf { it.isNotEmpty() }
                val fallbackFraction = local?.fraction ?: bytesLoader.startProgressFraction(bookId, routeSourceId)
                // Initialization complete under the Document-Lock complete  -  open,
                // rearrange, Position restore, Chapter load + Home probe  - 
                // BEFORE the Re-Layout-Observation starts. So can no Re-Layout simultaneously
                // with the Chapter-Probe am not-thread-safe Document work.
                documentMutex.withLock {
                    val doc = withContext(Dispatchers.IO) {
                        documentFactory.open(bytes, ".epub", viewportWidth, viewportHeight)
                    }
                    // Read the document's declared language and publish it so that
                    // the combine inside reflowConfig can resolve "auto" hyphenation
                    // once it catches up. We also resolve it eagerly below to avoid
                    // a stale first applyLayout (the combine propagates asynchronously,
                    // so reflowConfig.first() still carries the pre-docLanguage value).
                    val docLang = withContext(Dispatchers.IO) { doc.contentLanguage() }
                    _docLanguage.value = docLang
                    // Build the initial config synchronously: take the raw settings,
                    // resolve hyphenation with the just-read docLang, and override.
                    // This guarantees that the first applyLayout already uses the correct
                    // hyphenation, so when the combine catches up and reflowConfig emits
                    // the same resolved value, cfg == appliedConfig holds and
                    // observeReflowConfig does NOT fire a redundant relayout.
                    val rawConfig = reflowConfig.first()
                    val resolvedHyph = resolveHyphenationLang(settings.novelHyphenationLang.first(), docLang)
                    val initialConfig = rawConfig.copy(
                        hyphenation = if (resolvedHyph.isBlank()) Hyphenation.Off else Hyphenation.Language(resolvedHyph),
                    )
                    appliedConfig = initialConfig
                    withContext(Dispatchers.IO) {
                        doc.applyLayout(initialConfig)
                        if (savedAnchor != null) doc.seekToAnchor(savedAnchor)
                        else doc.seekToProgress(fallbackFraction)
                    }
                    document = doc
                    lastSavedAnchor = savedAnchor
                    val (count, startPage) = withContext(Dispatchers.IO) {
                        doc.pageCount() to doc.currentPage()
                    }
                    // EPUB-Metadata one-time for the Page-Header read (layout-independent).
                    _bookTitle.value = withContext(Dispatchers.IO) { doc.title() }
                    _bookAuthor.value = withContext(Dispatchers.IO) { doc.authors() }
                    _uiState.value = _uiState.value.copy(
                        loading = false,
                        pageCount = count,
                        currentPage = startPage.coerceIn(0, (count - 1).coerceAtLeast(0)),
                    )
                    loadChaptersLocked(doc)
                }
                refreshCurrentChapter()
                observeReflowConfig()
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = uiErrorOf(e),
                )
            }
        }
    }

    /**
     * Layers the opened Document at every Typography-Change new to and
     * **receives the Reading**: before the Re-Layout becomes the stabile Anker the
     * current place remembered, after again jumped  -  so jumps the Reader
     * at Zoom the Font not on a random Page. The already at
     * Open applied Configuration ([appliedConfig]) becomes skipped.
     */
    private fun observeReflowConfig() = viewModelScope.launch {
        reflowConfig.collect { cfg ->
            if (cfg != appliedConfig) relayout(cfg)
        }
    }

    private suspend fun relayout(cfg: ReflowConfig) {
        appliedConfig = cfg
        documentMutex.withLock {
            val doc = document ?: return
            val (pageCount, newPage) = withContext(Dispatchers.IO) {
                val anchor = doc.currentAnchor()
                doc.applyLayout(cfg)
                if (anchor.isNotEmpty()) doc.seekToAnchor(anchor)
                doc.pageCount() to doc.currentPage()
            }
            // Cache empty WITHOUT to recycle: the current displayed Bitmap becomes from
            // Compose still drawn. Recycle would they under the running Frame
            // detach ("trying to use a recycled bitmap"). The Reference fallen to
            // allow suffices  -  the native Pixel (Android O+ lie they in Native-Heap)
            // there the GC free, as no Composition they more holds.
            renderMutex.withLock { renderCache.clear() }
            _uiState.value = _uiState.value.copy(
                pageCount = pageCount,
                currentPage = newPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
                layoutGeneration = _uiState.value.layoutGeneration + 1,
            )
            // The Chapter-Anker stay valid (Xpointer, layout-independent), but their
            // Page has itself moved -> Home new calculate.
            recomputeChapterStartPagesLocked(doc)
        }
        refreshCurrentChapter()
    }

    /**
     * Loads the Table (ONCE je Document) and calculated the Pages-Start.
     * **Prerequisite:** the Caller holds [documentMutex]  -  this Variant accesses itself not.
     */
    private suspend fun loadChaptersLocked(doc: ReflowableDocument) {
        val list = withContext(Dispatchers.IO) { doc.chapters() }
        _chapters.value = list
        recomputeChapterStartPagesLocked(doc)
    }

    /**
     * Defines je Chapter the Page seines Anchor in **current** Layout, without the
     * visible Position to shift: before the Probe becomes the current Anker
     * remembered and after again jumped. **Prerequisite:** the Caller holds
     * [documentMutex]  -  the Seek-Loop may not with other Document run.
     */
    private suspend fun recomputeChapterStartPagesLocked(doc: ReflowableDocument) {
        val list = _chapters.value
        if (list.isEmpty()) {
            _chapterStartPages.value = emptyList()
            return
        }
        _chapterStartPages.value = withContext(Dispatchers.IO) {
            val keep = doc.currentAnchor()
            val pages = list.map { chapter ->
                if (chapter.anchor.isEmpty()) {
                    0
                } else {
                    doc.seekToAnchor(chapter.anchor)
                    doc.currentPage()
                }
            }
            if (keep.isNotEmpty()) doc.seekToAnchor(keep)
            pages
        }
    }

    /** Sets [currentChapterTitle] on the last Chapter, whose Home ≤ current Page lies. */
    private fun refreshCurrentChapter() {
        val list = _chapters.value
        val starts = _chapterStartPages.value
        if (list.isEmpty() || starts.size != list.size) {
            _currentChapterTitle.value = null
            return
        }
        val page = _uiState.value.currentPage
        val index = starts.indexOfLast { it <= page }
        _currentChapterTitle.value = list.getOrNull(index)?.title
    }

    fun setFontSizeEm(value: Float) = viewModelScope.launch { settings.setNovelFontSizeEm(value) }.let {}
    fun setLineHeight(value: Float) = viewModelScope.launch { settings.setNovelLineHeight(value) }.let {}
    fun setMargin(preset: String) = viewModelScope.launch { settings.setNovelMarginPreset(preset) }.let {}
    fun setFontFamily(family: String) = viewModelScope.launch { settings.setNovelFontFamily(family) }.let {}
    fun setTextAlign(align: String) = viewModelScope.launch { settings.setNovelTextAlign(align) }.let {}
    fun setHyphenation(lang: String) = viewModelScope.launch { settings.setNovelHyphenationLang(lang) }.let {}
    fun setFontWeight(value: Int) = viewModelScope.launch { settings.setNovelFontWeight(value) }.let {}

    /**
     * Renders the reflowed Page [index] (cached) in a Bitmap. The Cache-Hit
     * runs under [renderMutex]; the Cache-Miss renders native under [documentMutex]
     * (the Document is not thread-safe). Lock-Order always documentMutex →
     * renderMutex, identical to [relayout]  -  no Deadlock.
     */
    suspend fun renderPage(index: Int): Bitmap? = withContext(Dispatchers.IO) {
        renderMutex.withLock { renderCache[index] }?.let { return@withContext it }
        documentMutex.withLock {
            val doc = document ?: return@withContext null
            renderMutex.withLock { renderCache[index] }?.let { return@withLock it }
            val rp = doc.renderPage(index, zoom = 1f, rotation = 0)
            val bitmap = Bitmap.createBitmap(rp.pixels, rp.width, rp.height, Bitmap.Config.ARGB_8888)
            renderMutex.withLock { renderCache[index] = bitmap }
            bitmap
        }
    }

    fun nextPage() = navigateTo(_uiState.value.currentPage + 1)

    fun prevPage() = navigateTo(_uiState.value.currentPage - 1)

    override fun navigateTo(page: Int) {
        val count = _uiState.value.pageCount
        if (count == 0) return
        val target = page.coerceIn(0, count - 1)
        if (target != _uiState.value.currentPage) {
            _uiState.value = _uiState.value.copy(currentPage = target)
            refreshCurrentChapter()
        }
    }

    /**
     * Jumps to (layout-independent) Anker  -  for TOC-Selection and Search.
     * Liest the new Page out the current Layout and takes they as
     * Reading; the Screen triggers subsequently the Full-Refresh out (how at Scroll).
     */
    fun goToAnchor(anchor: String) {
        if (anchor.isEmpty()) return
        viewModelScope.launch {
            val newPage = documentMutex.withLock {
                val doc = document ?: return@launch
                withContext(Dispatchers.IO) {
                    doc.seekToAnchor(anchor)
                    doc.currentPage()
                }
            }
            navigateTo(newPage)
        }
    }

    /** Jumps to the relative Position [fraction] (0.0-1.0)  -  for "Go to %". */
    fun goToProgress(fraction: Float) {
        viewModelScope.launch {
            val newPage = documentMutex.withLock {
                val doc = document ?: return@launch
                withContext(Dispatchers.IO) {
                    doc.seekToProgress(fraction.coerceIn(0f, 1f))
                    doc.currentPage()
                }
            }
            navigateTo(newPage)
        }
    }

    /** Full-text off-main-thread; provides the Hit in Reading (empty = no). */
    suspend fun search(query: String): List<SearchHit> {
        if (query.isBlank()) return emptyList()
        return documentMutex.withLock {
            val doc = document ?: return emptyList()
            withContext(Dispatchers.IO) { doc.search(query) }
        }
    }

    /** Tap at page-relative pixel ([x],[y]) in bookmark mode: set or remove the word's bookmark. */
    fun onWordTap(x: Int, y: Int) {
        viewModelScope.launch {
            // Pass the displayed page so the engine seeks to it before the hit-test  -  renderPage may
            // serve a cached bitmap without moving the native view, which would otherwise desync the
            // native "current page" from the displayed page and resolve the wrong page (or nothing).
            val page = _uiState.value.currentPage
            val hit: WordHit = documentMutex.withLock {
                val doc = document ?: return@launch
                withContext(Dispatchers.IO) { doc.wordAt(page, x, y) }
            } ?: run {
                android.util.Log.w("NovelReader", "onWordTap: no word at page=$page ($x,$y)")
                return@launch
            }
            when (val r = toggleBookmark(bookmarksFlow.value, hit.xpointer)) {
                is ToggleResult.Remove -> bookmarks.remove(r.id)
                is ToggleResult.Set -> bookmarks.add(
                    NovelBookmark(
                        id = 0, sourceId = routeSourceId, bookId = bookId,
                        xpointer = hit.xpointer, number = r.number, label = null,
                        snippet = hit.word, createdAt = System.currentTimeMillis(),
                        // New bookmarks adopt the active default marker style and black colour;
                        // the pinned selector only changes this default, not existing bookmarks.
                        markerStyle = markerStyle.value, color = 0xFF000000.toInt(),
                    ),
                )
            }
        }
    }

    /** Page-relative rects of the bookmarks that fall on the currently rendered page. */
    suspend fun bookmarkRectsForCurrentPage(): Map<String, IntRect> {
        val xps = bookmarksFlow.value.map { it.xpointer }
        if (xps.isEmpty()) return emptyMap()
        // Pass the displayed page (see onWordTap) so the native view is seeked to it before the
        // markers are measured  -  otherwise a stale native page would hide the displayed page's marks.
        val page = _uiState.value.currentPage
        return documentMutex.withLock {
            val doc = document ?: return emptyMap()
            withContext(Dispatchers.IO) { doc.rectsFor(page, xps) }
        }
    }

    /** Jump to a bookmark's (layout-independent) anchor  -  same path as TOC/search; highlight it. */
    fun jumpToBookmark(xpointer: String) {
        _highlightedBookmark.value = xpointer
        goToAnchor(xpointer)
    }

    fun renameBookmark(id: Long, label: String?) =
        viewModelScope.launch { bookmarks.rename(id, label?.ifBlank { null }) }

    fun deleteBookmark(id: Long) = viewModelScope.launch { bookmarks.remove(id) }

    /** Sets the persisted default marker style applied to newly created bookmarks. */
    fun setDefaultMarkerStyle(style: String) =
        viewModelScope.launch { settings.setBookmarkMarkerStyle(style) }

    /** Sets the content colour (ARGB) drawn for a single bookmark's marker. */
    fun setBookmarkColor(id: Long, color: Int) =
        viewModelScope.launch { bookmarks.setColor(id, color) }

    /** Sets the marker style of a single existing bookmark. */
    fun setBookmarkMarkerStyle(id: Long, style: String) =
        viewModelScope.launch { bookmarks.setMarkerStyle(id, style) }

    /** Removes the given bookmarks in one transaction (multi-select delete). */
    fun deleteBookmarks(ids: List<Long>) =
        viewModelScope.launch { bookmarks.removeMany(ids) }

    /** Applies one content colour (ARGB) to all given bookmarks (multi-select). */
    fun applyColorToBookmarks(ids: List<Long>, color: Int) =
        viewModelScope.launch { bookmarks.setColorMany(ids, color) }

    /** Applies one marker style to all given bookmarks (multi-select). */
    fun applyMarkerStyleToBookmarks(ids: List<Long>, style: String) =
        viewModelScope.launch { bookmarks.setMarkerStyleMany(ids, style) }

    override fun onPageSettled(page: Int) {
        if (page != _uiState.value.currentPage) {
            _uiState.value = _uiState.value.copy(currentPage = page)
            refreshCurrentChapter()
        }
        persistProgress(page)
    }

    /**
     * Writes the Roman-Progress **local first** (Xpointer + coarse Share, `dirty = true`)
     * and pushes same Share as Percent to Komga  -  over same `pushProgress`-Path how
     * the other Reader. Succeeds the Push, becomes the Entry as synchronized marked; otherwise
     * remains it `dirty` (offline-first). Redundant Write on same Anker are
     * skipped.
     */
    private fun persistProgress(page: Int) {
        val src = routeSourceId
        viewModelScope.launch {
            val anchor = documentMutex.withLock {
                val doc = document ?: return@launch
                withContext(Dispatchers.IO) { doc.currentAnchor() }
            }
            if (anchor.isEmpty() || anchor == lastSavedAnchor) return@launch
            lastSavedAnchor = anchor
            val fraction = readingFraction(page)
            novelProgress.save(src, bookId, anchor, fraction)
            if (bytesLoader.pushNovelFraction(bookId, src, fraction)) {
                novelProgress.markSynced(src, bookId)
            }
        }
    }

    /** Reading 0.0..1.0 out Page and Page. Last Page = 1.0, otherwise index/(N-1). */
    private fun readingFraction(page: Int): Float {
        val lastIndex = (_uiState.value.pageCount - 1).coerceAtLeast(1)
        return (page.toFloat() / lastIndex).coerceIn(0f, 1f)
    }

    /** Reading as whole Percent (0-100) for the Status-Footer. */
    private fun percentOf(page: Int, pageCount: Int): Int {
        if (pageCount <= 1) return 0
        return ((page.toFloat() / (pageCount - 1)) * 100f).toInt().coerceIn(0, 100)
    }

    override fun toggleChrome() {
        _uiState.value = _uiState.value.copy(chromeVisible = !_uiState.value.chromeVisible)
    }

    private fun collectButtonEvents() = viewModelScope.launch {
        bus.events.collect { event ->
            when (event.button) {
                HardwareButton.PAGE_NEXT -> nextPage()
                HardwareButton.PAGE_PREV -> prevPage()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Last Stand at Close secure: the Anker SYNCHRONOUS read, as the Document
        // still open are; the (suspending) Persistence + the %-Push run in injected
        // [appScope], there [viewModelScope] here already cancelled becomes (offline-first: the
        // Write may not still lost go).
        persistOnClose()
        document?.close()
        document = null
        // Bitmaps only recycle, then the Cache empty  -  otherwise leaks the native Pixel.
        renderCache.values.forEach { it.recycle() }
        renderCache.clear()
    }

    private fun persistOnClose() {
        val doc = document ?: return
        val src = routeSourceId
        val anchor = doc.currentAnchor()
        if (anchor.isEmpty() || anchor == lastSavedAnchor) return
        lastSavedAnchor = anchor
        val fraction = readingFraction(_uiState.value.currentPage)
        appScope.launch {
            novelProgress.save(src, bookId, anchor, fraction)
            if (bytesLoader.pushNovelFraction(bookId, src, fraction)) {
                novelProgress.markSynced(src, bookId)
            }
        }
    }
}
