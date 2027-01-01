package com.inkleaf.app.ui.reader.comic

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.app.ui.reader.ReaderScaffold
import com.inkleaf.app.ui.reader.Viewer
import com.inkleaf.domain.eink.HardwareButton
import com.inkleaf.domain.repository.SettingsRepository
import com.panela.comiccutter.GuidedNavigator
import com.panela.comiccutter.GuidedPosition
import com.panela.comiccutter.NormRect
import com.panela.comiccutter.PanelGeometry
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** State of the comic reader for a page and the zoom status. */
data class ComicUiState(
    val guidedEnabled: Boolean = true,
    val zoomed: Boolean = false,
    val position: GuidedPosition = GuidedPosition(0, 0),
    /** Normalized panels of the current page (empty = full page/fallback). */
    val currentPanels: List<NormRect> = emptyList(),
    val chromeVisible: Boolean = false,
    /** Aspect ratio (width/height) of the current page; 0 = unknown. */
    val pageAspect: Float = 0f,
)

@HiltViewModel
class ComicReaderViewModel @Inject constructor(
    @ApplicationContext context: Context,
    imageLoader: ImageLoader,
    private val bus: HardwareButtonBus,
    private val settings: SettingsRepository,
    private val panelSourceProvider: PanelSourceProvider,
) : ViewModel(), Viewer {

    private val loader = ComicPageLoader(context, imageLoader)
    private val writer = MisdetectionWriter(context)
    private val panelCache = mutableMapOf<Int, List<NormRect>>()
    private val unitsPerPage = mutableMapOf<Int, Int>()
    private val aspectPerPage = mutableMapOf<Int, Float>()

    private val _uiState = MutableStateFlow(ComicUiState())
    val uiState: StateFlow<ComicUiState> = _uiState.asStateFlow()

    /** Overlay visibility as a separate flow for the shared [ReaderScaffold]. */
    override val chromeVisible: StateFlow<Boolean> = _uiState
        .map { it.chromeVisible }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _uiState.value.chromeVisible)

    /** Debug: draw detected panel frames as colored rectangles over the page. */
    val showPanelOverlay: StateFlow<Boolean> =
        settings.comicGuidedPanelOverlay.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** SAF folder URI for misdetection captures; `null` = not set, capture button hidden. */
    val misdetectionDir: StateFlow<String?> =
        settings.misdetectionDir.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Emits `true` on successful capture, `false` on failure (folder not set / I/O error). */
    private val _captureEvent = MutableSharedFlow<Boolean>()
    val captureEvent: SharedFlow<Boolean> = _captureEvent

    private var pageCount: Int = 0
    private var pages: List<ReaderPageImage> = emptyList()

    init {
        collectButtonEvents()
    }

    fun init(pageImages: List<ReaderPageImage>, startPage: Int) {
        if (pageImages.isEmpty()) {
            pages = emptyList(); pageCount = 0
            _uiState.value = ComicUiState()
            return
        }
        pages = pageImages
        pageCount = pageImages.size
        _uiState.value = ComicUiState(position = GuidedPosition(startPage.coerceIn(0, pageCount - 1), 0))
        ensurePanels(_uiState.value.position.page)
    }

    /** Number of navigation units of a page (>=1). Unknown → 1 (full page). */
    private fun unitsAt(page: Int): Int = unitsPerPage[page] ?: 1

    /** Detects the panels of a page (cached idempotently) and returns them normalized. */
    private suspend fun loadPanels(page: Int): List<NormRect> {
        if (page !in 0 until pageCount) return emptyList()
        panelCache[page]?.let { return it }
        val det = loader.detect(pages[page], panelSourceProvider.current())
        val norms = det.panels.map { PanelGeometry.normalize(it, det.pageWidth, det.pageHeight) }
        // Degenerate guard: fewer than 2 panels OR one panel >85 % of the page area → full page.
        val usable = if (norms.size < 2 || PanelGeometry.maxAreaFraction(norms) > 0.85f) emptyList() else norms
        panelCache[page] = usable
        unitsPerPage[page] = if (usable.isEmpty()) 1 else usable.size
        if (det.pageWidth > 0 && det.pageHeight > 0) {
            aspectPerPage[page] = det.pageWidth.toFloat() / det.pageHeight
        }
        return usable
    }

    private fun ensurePanels(page: Int) {
        if (panelCache.containsKey(page) || page !in 0 until pageCount) return
        viewModelScope.launch {
            val norms = loadPanels(page)
            if (_uiState.value.position.page == page) {
                val aspect = aspectPerPage[page] ?: _uiState.value.pageAspect
                _uiState.value = _uiState.value.copy(currentPanels = norms, pageAspect = aspect)
            }
        }
    }

    /** Tap on a normalized point of the full page. */
    fun onPageTap(xNorm: Float, yNorm: Float) {
        val s = _uiState.value
        if (s.guidedEnabled && s.currentPanels.size >= 2) {
            // Guided: zoom the tapped panel, gutter/edge → chrome.
            val hit = PanelGeometry.hitTest(xNorm, yNorm, s.currentPanels)
            if (hit != null) {
                _uiState.value = s.copy(zoomed = true, position = s.position.copy(unit = hit), chromeVisible = false)
            } else {
                toggleChrome()
            }
            return
        }
        // Fallback (0/1 panel) or guided off: third-zones for page turning.
        when {
            xNorm < 1f / 3f -> pageRelative(-1)
            xNorm > 2f / 3f -> pageRelative(1)
            else -> toggleChrome()
        }
    }

    fun next() = step(forward = true)
    fun previous() = step(forward = false)

    private fun step(forward: Boolean) {
        if (!_uiState.value.zoomed) return // Full-page turning is handled by the screen via the pager
        viewModelScope.launch {
            val s = _uiState.value
            // Detect the neighbor page first so that unitsAt() is correct
            // (going backwards must land on the REAL last panel of the previous page, not on 0).
            val neighbor = if (forward) s.position.page + 1 else s.position.page - 1
            if (neighbor in 0 until pageCount) loadPanels(neighbor)
            val target = (if (forward) GuidedNavigator.next(s.position, pageCount, ::unitsAt)
                          else GuidedNavigator.previous(s.position, pageCount, ::unitsAt))
                ?: return@launch
            val panels = panelCache[target.page] ?: emptyList()
            // Target page without detectable panels → full page (fallback), otherwise show the panel.
            val zoomed = panels.size >= 2
            val aspect = aspectPerPage[target.page] ?: _uiState.value.pageAspect
            _uiState.value = _uiState.value.copy(position = target, currentPanels = panels, zoomed = zoomed, pageAspect = aspect)
            ensurePanels(target.page + 1) // preload neighbor
        }
    }

    fun zoomOut() { _uiState.value = _uiState.value.copy(zoomed = false) }

    private fun collectButtonEvents() = viewModelScope.launch {
        bus.events.collect { event ->
            if (pageCount == 0) return@collect
            val forward = when (event.button) {
                HardwareButton.PAGE_NEXT -> true
                HardwareButton.PAGE_PREV -> false
            }
            if (_uiState.value.zoomed) {
                if (forward) next() else previous()
            } else {
                pageRelative(if (forward) 1 else -1)
            }
        }
    }

    /** Turn a whole page (not zoomed). The screen pulls the pager along via position.page. */
    private fun pageRelative(delta: Int) {
        if (_uiState.value.zoomed) return
        val target = (_uiState.value.position.page + delta).coerceIn(0, pageCount - 1)
        if (target == _uiState.value.position.page) return
        _uiState.value = _uiState.value.copy(
            position = GuidedPosition(target, 0),
            currentPanels = panelCache[target] ?: emptyList(),
            zoomed = false,
            pageAspect = aspectPerPage[target] ?: _uiState.value.pageAspect,
        )
        ensurePanels(target)
        ensurePanels(target + 1)
    }

    fun toggleGuided() {
        val s = _uiState.value
        _uiState.value = s.copy(guidedEnabled = !s.guidedEnabled, zoomed = false)
    }

    override fun toggleChrome() {
        _uiState.value = _uiState.value.copy(chromeVisible = !_uiState.value.chromeVisible)
    }

    /** Called by the screen when the full page has changed (pager settle). */
    fun onPageSettled(page: Int) {
        if (page == _uiState.value.position.page) return
        _uiState.value = _uiState.value.copy(
            position = GuidedPosition(page, 0),
            currentPanels = panelCache[page] ?: emptyList(),
            zoomed = false,
            pageAspect = aspectPerPage[page] ?: _uiState.value.pageAspect,
        )
        ensurePanels(page)
        ensurePanels(page + 1)
    }

    /**
     * Captures the current page as a PNG + sidecar JSON into [misdetectionDir].
     * Emits `true` to [captureEvent] on success, `false` if the folder is not configured or an
     * I/O error occurs.
     */
    fun captureMisdetection() {
        viewModelScope.launch {
            val dir = settings.misdetectionDir.first()
            if (dir == null) { _captureEvent.emit(false); return@launch }
            val page = _uiState.value.position.page
            if (pages.isEmpty()) { _captureEvent.emit(false); return@launch }
            val bmp = loader.loadFullBitmap(pages[page])
            if (bmp == null) { _captureEvent.emit(false); return@launch }
            val panels = panelCache[page].orEmpty()
            val sidecar = misdetectionSidecarJson(panels, bmp.width, bmp.height)
            val base = "${pages[page].bookRemoteId}_p${page + 1}"
                .replace(Regex("[^A-Za-z0-9_-]"), "_")
            val ok = writer.write(dir, base, bmp, sidecar)
            _captureEvent.emit(ok)
        }
    }

    /**
     * Tap-zone/scaffold navigation: navigate to an absolute full page. Identical to
     * the pager settle (full-page turning only happens unzoomed), so the pager
     * follows via `position.page`. The comic screen currently turns the full page
     * itself via the pager; this method fulfils the shared contract.
     */
    fun navigateTo(page: Int) {
        if (_uiState.value.zoomed) return
        onPageSettled(page.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
    }
}
