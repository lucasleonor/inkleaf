package com.inkleaf.app.ui.reader

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.domain.eink.HardwareButton
import com.inkleaf.domain.repository.SettingsRepository
import com.panela.comiccutter.GuidedNavigator
import com.panela.comiccutter.GuidedPosition
import com.panela.comiccutter.NormRect
import com.panela.comiccutter.PanelGeometry
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** State the Comic-Readers for a Page and the Zoom-Status. */
data class ComicUiState(
    val guidedEnabled: Boolean = true,
    val zoomed: Boolean = false,
    val position: GuidedPosition = GuidedPosition(0, 0),
    /** Normalized Panels the current Page (empty = Full/Fallback). */
    val currentPanels: List<NormRect> = emptyList(),
    val chromeVisible: Boolean = false,
    /** Aspect (Wide/Height) the current Page; 0 = unknown. */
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

    /** Overlay-Visibility as own Flow for the shared [ReaderScaffold]. */
    override val chromeVisible: StateFlow<Boolean> = _uiState
        .map { it.chromeVisible }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _uiState.value.chromeVisible)

    /** Debug: recognized Panel-Frame as colored Rectangles over the Page lay. */
    val showPanelOverlay: StateFlow<Boolean> =
        settings.guidedPanelOverlay.stateIn(viewModelScope, SharingStarted.Eagerly, false)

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

    /** Number Navigations-Units a Page (>=1). Unknown → 1 (Full). */
    private fun unitsAt(page: Int): Int = unitsPerPage[page] ?: 1

    /** Detects the Panels a Page (idempotent cached) and there they normalized back. */
    private suspend fun loadPanels(page: Int): List<NormRect> {
        if (page !in 0 until pageCount) return emptyList()
        panelCache[page]?.let { return it }
        val det = loader.detect(pages[page], panelSourceProvider.current())
        val norms = det.panels.map { PanelGeometry.normalize(it, det.pageWidth, det.pageHeight) }
        // Degenerate-Guard: less as 2 Panels OR a Panel >85 % Page → Full.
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

    /** Tap on normalized Punkt the Full. */
    fun onPageTap(xNorm: Float, yNorm: Float) {
        val s = _uiState.value
        if (s.guidedEnabled && s.currentPanels.size >= 2) {
            // Guided: tapped Panel zoom, Gutter/Rand → Chrome.
            val hit = PanelGeometry.hitTest(xNorm, yNorm, s.currentPanels)
            if (hit != null) {
                _uiState.value = s.copy(zoomed = true, position = s.position.copy(unit = hit), chromeVisible = false)
            } else {
                toggleChrome()
            }
            return
        }
        // Fallback (0/1 Panel) or Guided out: Third-Zones to Page-turn.
        when {
            xNorm < 1f / 3f -> pageRelative(-1)
            xNorm > 2f / 3f -> pageRelative(1)
            else -> toggleChrome()
        }
    }

    fun next() = step(forward = true)
    fun previous() = step(forward = false)

    private fun step(forward: Boolean) {
        if (!_uiState.value.zoomed) return // Full-Scroll does the Screen over the Pager
        viewModelScope.launch {
            val s = _uiState.value
            // Adjacent first safe detect, so unitsAt() correct are
            // (Backward must on the REAL last Panel the Previous land, not on 0).
            val neighbor = if (forward) s.position.page + 1 else s.position.page - 1
            if (neighbor in 0 until pageCount) loadPanels(neighbor)
            val target = (if (forward) GuidedNavigator.next(s.position, pageCount, ::unitsAt)
                          else GuidedNavigator.previous(s.position, pageCount, ::unitsAt))
                ?: return@launch
            val panels = panelCache[target.page] ?: emptyList()
            // Target without recognizable Panels → Full (Fallback), otherwise Panel show.
            val zoomed = panels.size >= 2
            val aspect = aspectPerPage[target.page] ?: _uiState.value.pageAspect
            _uiState.value = _uiState.value.copy(position = target, currentPanels = panels, zoomed = zoomed, pageAspect = aspect)
            ensurePanels(target.page + 1) // Neighbor preload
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

    /** Whole Page scroll (not zoomed). The Screen pulls the Pager over position.page after. */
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

    /** Becomes from Screen called, if the Full switched has (Pager-Settle). */
    override fun onPageSettled(page: Int) {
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
     * Tap-Zones-/Scaffold-Navigation: absolute Full control. Identical to
     * Pager-Settle (Full-Scroll occurs only ungezoomt), so the Pager
     * over `position.page` catches. The Comic-Screen scrolls the Full
     * today itself over the Pager; this Method fulfills the shared Contract.
     */
    override fun navigateTo(page: Int) {
        if (_uiState.value.zoomed) return
        onPageSettled(page.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
    }
}
