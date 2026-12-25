package com.inkleaf.app.ui.reader

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.hilt.navigation.compose.hiltViewModel
import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.ui.components.FilteredReaderAsyncImage
import coil.request.ImageRequest
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.ui.icons.AppIcons
import com.panela.comiccutter.PanelGeometry

/**
 * Guided Comic-Reader (ViewerMode.COMIC): shows the full Page over a
 * Coil-Pager and zooms in guided Mode per [graphicsLayer] on individual
 * Panels. Navigation occurs in 7a exclusively over Tap-Zones; the
 * Hardware-Tasten-Control follows separate in 7b.
 *
 * The [ComicReaderViewModel] is the only Source for the visible
 * Page (`state.position.page`) and the Zoom-State.
 *
 * Background + Overlay run over [ReaderScaffold]; the Tap-Zones are here
 * bespoke (Panel-Hit-Test, Zoom, Letterbox-normalized Coordinates) and live
 * therefore in the Content-Lambda within the [BoxWithConstraints], where the
 * Viewport-Geometry available are. The Scaffold-Standard-Third access not
 * (`tapZones = null` → no Host-Tap-Layer; the Comic is the Escape-Luke).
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
    onToggleMode: () -> Unit = {},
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

    // Pager-Settle (e.g. manual Swipe) -> ViewModel inform
    LaunchedEffect(pagerState.currentPage) { comicVm.onPageSettled(pagerState.currentPage) }

    // INTEGRATION 1: position.page -> Pager synchronize.
    // Panel-Navigation (next()/previous()) can Page exceed and
    // so position.page change; the Pager must catch, otherwise shows it the
    // wrong Page under the Zoom. The Feedback is stable:
    // scrollToPage -> onPageSettled(page) == position.page -> early-return in VM.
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
        // Navigation runs here complete over the bespoke Tap-Zones / the ViewModel.
        onPrev = {},
        onNext = {},
        // Bespoke Tap-Zones leben in the Content-Lambda (Panel-Hit-Test needs Viewport-Geometry)
        // → no Host-Tap-Layer + no Standard-Hints.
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
            ReaderModeAction(onToggleMode, "To Webtoon-Mode switch")
        },
    ) {
        // Smaller Rand: Panel fills the Viewport as full (without Crop). Larger Value = more Air.
        val marginFraction = 0.02f

        BoxWithConstraints(Modifier.fillMaxSize()) {
            // At ContentScale.Fit becomes the Page into Viewport fitted and lateral
            // or top/bottom with Letterbox-Bar centered. Tap-Normalization and
            // Panel-Pivot must against this actually depicted Content-Rectangle
            // compute, not against the full Viewport.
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

            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { pageIndex ->
                val pageImage = pages[pageIndex]
                val request = remember(pageImage) {
                    ImageRequest.Builder(ctx).data(pageImage)
                        .crossfade(false).build()
                }
                val isCurrent = pageIndex == state.position.page
                val panel = if (isCurrent && state.zoomed) state.currentPanels.getOrNull(state.position.unit) else null
                val mod = if (panel != null) {
                    val scale = PanelGeometry.fitScale(panel, contentW, contentH, vw, vh, marginFraction = marginFraction)
                    // Panel-Center (in Viewport-Pixels) on the Viewport-Center push AND scale,
                    // so exact the Panel-Content centered full-screen shown becomes. transformOrigin
                    // top-left (0,0) + Translation are necessary: only a Pivot would the Panel at its
                    // Off-Center-Position fix instead it to center.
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

            // Debug-Overlay: recognized Panel-Frame as green Rectangles with Reading-Index
            // and Confidence-Score (#1  0.83) top-links. rememberTextMeasurer must in the
            // Composable-Scope stand (not in DrawScope-Lambda).
            // no pointerInput → Taps happen through.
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
                        // Darker Background behind the Label for E-Ink-Readability (no Anti-Aliasing necessary).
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
