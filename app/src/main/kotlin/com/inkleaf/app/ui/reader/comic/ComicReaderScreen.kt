package com.inkleaf.app.ui.reader.comic

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.FilteredReaderAsyncImage
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.app.ui.components.pagerFlingBehavior
import com.inkleaf.app.ui.reader.ReaderScaffold
import com.inkleaf.app.ui.reader.ReadingSessionEffect
import com.inkleaf.domain.model.ImageReaderMode
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.ui.icons.AppIcons
import com.panela.comiccutter.PanelGeometry

/**
 * Guided comic reader (ImageReaderMode.COMIC): shows the full page via a
 * Coil pager and, in guided mode, zooms onto individual panels via
 * [graphicsLayer]. In 7a navigation happens exclusively via tap zones; the
 * hardware button controls follow separately in 7b.
 *
 * The [ComicReaderViewModel] is the single source of truth for the visible
 * page (`state.position.page`) and the zoom state.
 *
 * Background + overlay run via [ReaderScaffold]; the tap zones are bespoke
 * here (panel hit-testing, zoom, letterbox-normalized coordinates) and
 * therefore live in the content lambda inside [BoxWithConstraints], where the
 * viewport geometry is available. The scaffold's default thirds do not apply
 * (`tapZones = null` → no host tap layer; the comic is the escape hatch).
 */
@Composable
fun ComicReaderScreen(
    pages: List<ReaderPageImage>,
    initialPage: Int,
    readerKind: ReaderKind,
    bookRemoteId: String,
    sourceId: Long,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    comicVm: ComicReaderViewModel = hiltViewModel(),
) {
    val ctx = LocalContext.current
    val pageCount = pages.size
    if (pageCount == 0) return

    val s = LocalStrings.current

    LaunchedEffect(Unit) {
        comicVm.init(pages, initialPage)
    }

    // Toast feedback for capture result.
    LaunchedEffect(Unit) {
        comicVm.captureEvent.collect { ok ->
            val msg = if (ok) s.misdetectionCaptured else s.misdetectionCaptureFailed
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        }
    }

    val misdetectionDir by comicVm.misdetectionDir.collectAsState()
    val state by comicVm.uiState.collectAsState()

    ReadingSessionEffect(readerKind, bookRemoteId, sourceId, state.position.page)
    val showOverlay by comicVm.showPanelOverlay.collectAsState()
    val pagerState = rememberPagerState(initialPage = initialPage) { pageCount }
    val eink = LocalEinkMode.current

    // Pager settle (e.g. manual swipe) -> notify the ViewModel
    LaunchedEffect(pagerState.currentPage) { comicVm.onPageSettled(pagerState.currentPage) }

    // INTEGRATION 1: sync position.page -> pager.
    // Panel navigation (next()/previous()) can cross page boundaries and thus
    // change position.page; the pager must follow, otherwise it shows the
    // wrong page image under the zoom. The feedback loop is stable:
    // scrollToPage -> onPageSettled(page) == position.page -> early return in the VM.
    LaunchedEffect(state.position.page) {
        if (state.position.page != pagerState.currentPage) {
            pagerState.scrollToPage(state.position.page)
        }
    }

    ReaderScaffold(
        modifier = Modifier.testTag("reader_comic"),
        chrome = comicVm,
        title = "${state.position.page + 1} / $pageCount",
        onBack = onBack,
        onHome = onHome,
        onSettings = onSettings,
        // Navigation here runs entirely via the bespoke tap zones / the ViewModel.
        onPrev = {},
        onNext = {},
        // Bespoke tap zones live in the content lambda (panel hit-testing needs viewport geometry)
        // → no host tap layer + no default hints.
        tapZones = null,
        showTapZoneHints = false,
        actions = {
            if (misdetectionDir != null) {
                IconButton(onClick = { comicVm.captureMisdetection() }) {
                    Icon(
                        AppIcons.OctagonMinus,
                        contentDescription = s.misdetectionCapture,
                        tint = Color.White,
                    )
                }
            }
            IconButton(onClick = { comicVm.toggleGuided() }) {
                Icon(
                    AppIcons.PanelMode,
                    contentDescription = if (state.guidedEnabled) s.readerPanelModeOff else s.readerPanelModeOn,
                    tint = if (state.guidedEnabled) Color.White else Color.Gray,
                )
            }
        },
    ) {
        // Small margin: the panel fills the viewport as much as possible (without cropping). Larger value = more breathing room.
        val marginFraction = 0.02f

        BoxWithConstraints(Modifier.fillMaxSize()) {
            // With ContentScale.Fit the page is fitted into the viewport and centered
            // horizontally resp. top/bottom with letterbox bars. Tap normalization and
            // the panel pivot must be computed against this actually displayed content
            // rect, not against the full viewport.
            val vw = constraints.maxWidth.toFloat()
            val vh = constraints.maxHeight.toFloat()
            val aspect = if (state.pageAspect > 0f) state.pageAspect else vw / vh
            val contentW: Float
            val contentH: Float
            if (aspect < vw / vh) {
                contentH = vh; contentW = vh * aspect
            } else {
                contentW = vw; contentH = vw / aspect
            }
            val offX = (vw - contentW) / 2f
            val offY = (vh - contentH) / 2f

            HorizontalPager(
                state = pagerState,
                // E-ink: swiping snaps immediately to the target page (no animated settle/ghosting).
                flingBehavior = pagerFlingBehavior(pagerState, eink),
                modifier = Modifier.fillMaxSize(),
            ) { pageIndex ->
                val pageImage = pages[pageIndex]
                val request = remember(pageImage) {
                    ImageRequest.Builder(ctx).data(pageImage)
                        .crossfade(false).build()
                }
                val isCurrent = pageIndex == state.position.page
                val panel = if (isCurrent && state.zoomed) state.currentPanels.getOrNull(state.position.unit) else null
                val mod = if (panel != null) {
                    val scale = PanelGeometry.fitScale(panel, contentW, contentH, vw, vh, marginFraction = marginFraction)
                    // Move the panel center (in viewport pixels) to the viewport center AND scale,
                    // so that exactly the panel content is shown centered and filling the screen. transformOrigin
                    // top-left (0,0) + translation is required: a pivot alone would fix the panel at its
                    // off-center position instead of centering it.
                    val cx = offX + panel.centerX * contentW
                    val cy = offY + panel.centerY * contentH
                    Modifier.fillMaxSize().graphicsLayer(
                        scaleX = scale, scaleY = scale,
                        transformOrigin = TransformOrigin(0f, 0f),
                        translationX = vw / 2f - scale * cx,
                        translationY = vh / 2f - scale * cy,
                    )
                } else Modifier.fillMaxSize()

                FilteredReaderAsyncImage(
                    model = request,
                    contentDescription = "Page ${pageIndex + 1}",
                    modifier = mod,
                    contentScale = ContentScale.Fit,
                )
            }

            // Debug overlay: detected panel frames as green rectangles with reading-order index
            // and confidence score (#1  0.83) at top-left. rememberTextMeasurer must live in the
            // composable scope (not in the DrawScope lambda).
            // no pointerInput → taps pass through.
            if (showOverlay && !state.zoomed && state.currentPanels.isNotEmpty()) {
                val textMeasurer = rememberTextMeasurer()
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 9f)
                    state.currentPanels.forEachIndexed { i, p ->
                        val tl = Offset(offX + p.left * contentW, offY + p.top * contentH)
                        drawRect(
                            color = Color(0xFF00C800),
                            topLeft = tl,
                            size = Size(p.width * contentW, p.height * contentH),
                            style = stroke,
                        )
                        val label = "#${i + 1}  ${"%.2f".format(p.score)}"
                        val measured = textMeasurer.measure(label)
                        // Dark background behind the label for e-ink readability (no anti-aliasing needed).
                        drawRect(
                            color = Color(0xCC000000),
                            topLeft = tl,
                            size = Size(measured.size.width + 12f, measured.size.height + 8f),
                        )
                        drawText(measured, color = Color.White, topLeft = Offset(tl.x + 6f, tl.y + 4f))
                    }
                }
            }

            Box(
                Modifier.fillMaxSize().pointerInput(state.zoomed, state.guidedEnabled, state.currentPanels) {
                    detectTapGestures { offset ->
                        if (state.zoomed) {
                            when {
                                offset.x < vw / 3f -> comicVm.previous()
                                offset.x > vw * 2f / 3f -> comicVm.next()
                                else -> comicVm.zoomOut()
                            }
                        } else {
                            val xN = ((offset.x - offX) / contentW).coerceIn(0f, 1f)
                            val yN = ((offset.y - offY) / contentH).coerceIn(0f, 1f)
                            comicVm.onPageTap(xN, yN)
                        }
                    }
                },
            )
        }
    }
}
