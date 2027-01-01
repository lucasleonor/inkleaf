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

/** State of the novel reader: reflowed pages for the current viewport size. */
data class NovelUiState(
    val loading: Boolean = true,
    val error: UiError? = null,
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val chromeVisible: Boolean = false,
    /**
     * Counter incremented on **every** completed re-layout (typography change).
     * The screen additionally keys page rendering on this so that a fresh bitmap
     * is rendered after a re-layout — even when the page count stays unchanged.
     * Otherwise Compose would keep drawing the old (cache-evicted) bitmap reference.
     */
    val layoutGeneration: Int = 0,
)

/**
 * Novel reader ViewModel (ReaderKind.NOVEL): opens the EPUB via the
 * crengine reflow engine (seam B) and reflows it to the viewport's pixel size.
 * The bytes come through the same [EpubBytesLoader] as the paginated path
 * (local download or stream) — no separate fetch path.
 *
 * Dedicated ViewModel (analogous to [ComicReaderViewModel]) that fulfils the shared
 * [Viewer] contract and feeds the [ReaderScaffold]. The
 * hardware buttons run through the [HardwareButtonBus] (page forward/back),
 * exactly like in the other readers.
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
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel(), Viewer {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])
    private val forceStream: Boolean = savedStateHandle.get<Boolean>("stream") ?: false

    /** Source of this work (seam A) — from navigation, not "the first/active" one. */
    private val routeSourceId: Long = checkNotNull(savedStateHandle["sourceId"])

    private val _uiState = MutableStateFlow(NovelUiState())
    val uiState: StateFlow<NovelUiState> = _uiState.asStateFlow()

    /** EPUB content language read once after open() — drives "auto" hyphenation resolution. */
    private val _docLanguage = MutableStateFlow("")

    /**
     * Global novel typography as [ReflowConfig], composed from the persisted
     * settings flows (+ [_docLanguage]) via the pure [NovelSettings] mapper.
     * Single source of truth — the UI reads here, writes via the setters.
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
            combine(
                settings.novelTextAlign,
                settings.novelHyphenationLang,
                settings.novelFontWeight,
                _docLanguage,
            ) { align, hyph, weight, docLang ->
                Triple(align, resolveHyphenationLang(hyph, docLang), weight)
            },
            combine(
                settings.novelDarkMode,
                settings.novelOverrideStyles,
            ) { darkMode, overrideStyles -> darkMode to overrideStyles },
        ) { alignHyphWeight, darkOverride -> alignHyphWeight to darkOverride },
    ) { fontSizeEm, lineHeight, marginPreset, fontFamily, rest ->
        val (alignHyphWeight, darkOverride) = rest
        NovelSettings(
            fontSizeEm = fontSizeEm,
            lineHeight = lineHeight,
            marginPreset = marginPreset,
            fontFamily = fontFamily,
            textAlign = alignHyphWeight.first,
            hyphenationLang = alignHyphWeight.second,
            fontWeight = alignHyphWeight.third,
            darkMode = darkOverride.first,
            overrideStyles = darkOverride.second,
        ).toReflowConfig()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ReflowConfig.DEFAULT)

    val availableNovelFonts =
        catalog.allNovelFonts.stateIn(viewModelScope, SharingStarted.Eagerly, NovelFonts.ALL)
    val fontSampleFiles =
        catalog.fontSampleFiles.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Overlay visibility as a separate flow for the shared [ReaderScaffold]. */
    override val chromeVisible: StateFlow<Boolean> = _uiState
        .map { it.chromeVisible }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _uiState.value.chromeVisible)

    /**
     * Table of contents of the opened novel (flat, depth-marked). Loaded once
     * after open/re-layout — the anchors are layout-independent (XPointer),
     * so the list stays valid across typography changes.
     */
    private val _chapters = MutableStateFlow<List<Chapter>>(emptyList())
    val chapters: StateFlow<List<Chapter>> = _chapters.asStateFlow()

    /**
     * Page start index per chapter in the **current** layout: determines the current
     * chapter from the page. Must be recomputed after every re-layout because
     * the page mapping of the (stable) anchors shifts with the typography.
     */
    private val _chapterStartPages = MutableStateFlow<List<Int>>(emptyList())

    private val _currentChapterTitle = MutableStateFlow<String?>(null)

    /** Title of the chapter the current page is in (or `null` if none). */
    val currentChapterTitle: StateFlow<String?> = _currentChapterTitle.asStateFlow()

    /**
     * Chapter start positions as a fraction 0–1 of the book (start page / last page) in
     * the **current** layout — the dots on the page footer's progress bar.
     */
    val chapterFractions: StateFlow<List<Float>> =
        combine(_chapterStartPages, _uiState) { starts, ui ->
            val last = (ui.pageCount - 1).toFloat()
            if (last <= 0f) emptyList()
            else starts.map { (it / last).coerceIn(0f, 1f) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Work title + author from the EPUB metadata — for the page header (left). */
    private val _bookTitle = MutableStateFlow("")
    val bookTitle: StateFlow<String> = _bookTitle.asStateFlow()
    private val _bookAuthor = MutableStateFlow("")
    val bookAuthor: StateFlow<String> = _bookAuthor.asStateFlow()

    /** Reading fraction 0–100 % of the current page — for the status footer. */
    val progressPercent: StateFlow<Int> = _uiState
        .map { percentOf(it.currentPage, it.pageCount) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Local-only bookmarks of this work (seam A, never synced). */
    val bookmarksFlow: StateFlow<List<NovelBookmark>> =
        bookmarks.observe(routeSourceId, bookId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Ephemeral toggle: tapping a word sets/removes its bookmark while on. */
    private val _bookmarkMode = MutableStateFlow(false)
    val bookmarkMode: StateFlow<Boolean> = _bookmarkMode.asStateFlow()
    fun toggleBookmarkMode() { _bookmarkMode.value = !_bookmarkMode.value }

    /**
     * The xpointer last jumped to from the bookmark list. Its on-page marker is drawn extra-thick so
     * that, with several bookmarks on the same page, it is clear which word was opened.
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
     * Serializes **every** access to the native [ReflowableDocument]:
     * the reflow engine is explicitly not thread-safe, but the reader touches it
     * from multiple `Dispatchers.IO` coroutines (re-layout, anchor read/set, search,
     * chapter probing). Without this lock, e.g. [recomputeChapterStartPages]
     * (seek loop) would race with [persistProgress] (`currentAnchor`) and corrupt the native
     * state. All document-touching blocks run under this lock.
     */
    private val documentMutex = Mutex()
    private var opened = false

    /** Last persisted anchor — prevents redundant write/push operations per page. */
    private var lastSavedAnchor: String? = null

    /** Typography last applied to the document — prevents a redundant
     *  re-layout for the configuration already used when opening. */
    private var appliedConfig: ReflowConfig? = null

    init {
        collectButtonEvents()
    }

    /**
     * Opens the EPUB for the [viewportWidth]×[viewportHeight] viewport and
     * reflows it with the globally persisted typography ([reflowConfig]).
     * Idempotent: a repeated call with the same size is a no-op (the screen
     * calls it on first layout). Afterwards the re-layout observation starts.
     */
    fun open(viewportWidth: Int, viewportHeight: Int) {
        if (opened || viewportWidth <= 0 || viewportHeight <= 0) return
        opened = true
        viewModelScope.launch {
            runCatching {
                val bytes = bytesLoader.load(bookId, routeSourceId, forceStream)
                // ONE coherent resume: the local XPointer is the truth (exact,
                // font/viewport-independent). If it is missing, fall back to the coarse Komga % progress
                // (cross-device). The anchor ALWAYS takes precedence over the fraction.
                val local = novelProgress.get(routeSourceId, bookId)
                val savedAnchor = local?.anchor?.takeIf { it.isNotEmpty() }
                val fallbackFraction = local?.fraction ?: bytesLoader.startProgressFraction(bookId, routeSourceId)
                // Complete the initialisation fully under the document lock — open,
                // reflow, restore position, load chapters + probe start pages —
                // BEFORE the re-layout observation starts. This way no re-layout can
                // work on the non-thread-safe document concurrently with chapter probing.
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
                    // Read the EPUB metadata once for the page header (layout-independent).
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
     * Reflows the opened document on every typography change and
     * **preserves the reading position**: before the re-layout the stable anchor of the
     * current position is remembered, then seeked back to afterwards — so the reader
     * does not jump to a random page when the font size is increased. The configuration
     * already applied on open ([appliedConfig]) is skipped.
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
            // Clear the cache WITHOUT recycling: the currently displayed bitmap is still
            // being drawn by Compose. Recycling would pull it away under the running frame
            // ("trying to use a recycled bitmap"). Dropping the reference is enough —
            // the native pixels (Android O+: they live in the native heap)
            // are released by the GC once no composition holds them anymore.
            renderMutex.withLock { renderCache.clear() }
            _uiState.value = _uiState.value.copy(
                pageCount = pageCount,
                currentPage = newPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
                layoutGeneration = _uiState.value.layoutGeneration + 1,
            )
            // The chapter anchors remain valid (XPointer, layout-independent), but their
            // page mapping has shifted -> recompute the start pages.
            recomputeChapterStartPagesLocked(doc)
        }
        refreshCurrentChapter()
    }

    /**
     * Loads the table of contents (once per document) and computes the page start indices.
     * **Precondition:** the caller holds [documentMutex] — this variant does not lock itself.
     */
    private suspend fun loadChaptersLocked(doc: ReflowableDocument) {
        val list = withContext(Dispatchers.IO) { doc.chapters() }
        _chapters.value = list
        recomputeChapterStartPagesLocked(doc)
    }

    /**
     * Determines for each chapter the page of its anchor in the **current** layout without
     * shifting the visible position: before probing, the current anchor is
     * remembered and seeked back to afterwards. **Precondition:** the caller holds
     * [documentMutex] — the seek loop must not race with other document accesses.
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

    /** Sets [currentChapterTitle] to the last chapter whose start page ≤ current page. */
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
    fun setDarkMode(dark: Boolean) = viewModelScope.launch { settings.setNovelDarkMode(dark) }.let {}
    fun setOverrideStyles(override: Boolean) = viewModelScope.launch { settings.setNovelOverrideStyles(override) }.let {}

    /**
     * Renders the reflowed page [index] (cached) into a bitmap. The cache hit
     * runs under [renderMutex]; the cache miss renders natively under [documentMutex]
     * (the document is not thread-safe). Lock order is always documentMutex →
     * renderMutex, identical to [relayout] — no deadlock.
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

    fun navigateTo(page: Int) {
        val count = _uiState.value.pageCount
        if (count == 0) return
        val target = page.coerceIn(0, count - 1)
        if (target != _uiState.value.currentPage) {
            _uiState.value = _uiState.value.copy(currentPage = target)
            refreshCurrentChapter()
        }
    }

    /**
     * Jumps to the (layout-independent) anchor — for TOC selection and search hits.
     * Reads the new page from the current layout and adopts it as the
     * reading position; the screen then triggers the full refresh (as when paging).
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

    /** Jumps to the relative position [fraction] (0.0–1.0) — for "Go to %". */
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

    /** Full-text search off the main thread; returns the hits in reading order (empty = none). */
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
            // Pass the displayed page so the engine seeks to it before the hit-test — renderPage may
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
        // markers are measured — otherwise a stale native page would hide the displayed page's marks.
        val page = _uiState.value.currentPage
        return documentMutex.withLock {
            val doc = document ?: return emptyMap()
            withContext(Dispatchers.IO) { doc.rectsFor(page, xps) }
        }
    }

    /** Jump to a bookmark's (layout-independent) anchor — same path as TOC/search; highlight it. */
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

    fun onPageSettled(page: Int) {
        if (page != _uiState.value.currentPage) {
            _uiState.value = _uiState.value.copy(currentPage = page)
            refreshCurrentChapter()
        }
        persistProgress(page)
    }

    /**
     * Writes the novel progress **locally first** (XPointer + coarse fraction, `dirty = true`)
     * and pushes the same fraction as a percentage to Komga — via the same `pushProgress` path as
     * the other readers. If the push succeeds, the entry is marked as synced; otherwise
     * it stays `dirty` (offline-first). Redundant writes on the same anchor are skipped.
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

    /** Reading fraction 0.0..1.0 from page index and page count. Last page = 1.0, else index/(N-1). */
    private fun readingFraction(page: Int): Float {
        val lastIndex = (_uiState.value.pageCount - 1).coerceAtLeast(1)
        return (page.toFloat() / lastIndex).coerceIn(0f, 1f)
    }

    /** Reading fraction as whole percent (0–100) for the status footer. */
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
        // Save the last state on close: read the anchor SYNCHRONOUSLY while the document
        // is still open; the (suspending) persistence + the % push run in the injected
        // [appScope], because [viewModelScope] is already cancelled here (offline-first: the
        // write must not be silently lost).
        persistOnClose()
        document?.close()
        document = null
        // Recycle the bitmaps first, then clear the cache — otherwise the native pixel memory leaks.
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
