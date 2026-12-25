package com.inkleaf.app.ui.reader

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.ui.components.FilteredReaderAsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.inkleaf.domain.model.DisplayMode
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.ui.slots.ReaderTapZones
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Share a Screen, the at Frame-Sprung as Overlap receive remains (≈30%). */
private const val FRAME_OVERLAP = 0.30f

/**
 * Webtoon-Reader: all Chapter seamless among (FillWidth, full Wide),
 * always in Fullscreen. A Tip in the Center hides a translucent Overlay
 * with Back-Button a/out  -  without the Scroll to change.
 *
 * - [DisplayMode.SMARTPHONE]: free scrollbar with Smooth-Scroll; Frame-Tasten animated.
 * - [DisplayMode.EINK]: no Free-Scroll. "Scroll" = Frame-Sprung to ~1 Screen
 *   over the Tap-Zones **links/right** as Hardware-/Volume-Tasten ([frameSteps]),
 *   without Animation and with a GC-Full-Refresh per Frame.
 *
 * Overlay/Footer run over [ReaderScaffold]; the Tap-Zones are declarative over `tapZones`
 * with bespoke Actions assigned (E-Ink-gated Frame-Jumps instead Pages-Navigation)  -  the
 * Host-Third-Geometry remains, only the Zones-Actions are here other.
 */
@Composable
fun WebtoonReaderScreen(
    pages: List<ReaderPageImage>,
    initialPage: Int,
    readerKind: ReaderKind,
    bookRemoteId: String,
    sourceId: Long,
    displayMode: DisplayMode,
    frameSteps: Flow<Int>,
    chrome: Viewer,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    onPageVisible: (Int) -> Unit,
    onToggleMode: () -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pageCount = pages.size
    val eink = displayMode == DisplayMode.EINK

    ReadingSessionEffect(readerKind, bookRemoteId, sourceId, listState.firstVisibleItemIndex)

    // Placeholder-Height for still not loaded Pages: ≈ a Screen. So
    // reserves each item's space before the image is there  -  the LazyColumn
    // composed only the visible + next Items and triggers not Hundreds
    // simultaneous Picture-Requests out (otherwise Lade-Storm at long Strips).
    val placeholderHeight = LocalConfiguration.current.screenHeightDp.dp

    // Frame-Sprung: ~1 Screen (with Overlap). E-Ink without Animation; Smartphone animated.
    suspend fun jumpFrame(direction: Int) {
        val viewport = listState.layoutInfo.viewportSize.height
        if (viewport <= 0) return
        val delta = direction * viewport * (1f - FRAME_OVERLAP)
        if (eink) listState.scrollBy(delta) else listState.animateScrollBy(delta)
    }

    // Hardware-/Volume-Tasten → Frame-Sprung
    LaunchedEffect(frameSteps, eink) {
        frameSteps.collect { jumpFrame(it) }
    }

    // Track progress (chapter-accurate in ViewModel).
    LaunchedEffect(listState.firstVisibleItemIndex) {
        onPageVisible(listState.firstVisibleItemIndex)
    }

    ReaderScaffold(
        modifier = Modifier.testTag("reader_webtoon"),
        chrome = chrome,
        title = "${listState.firstVisibleItemIndex + 1} / $pageCount",
        onBack = onBack,
        onHome = onHome,
        onSettings = onSettings,
        // Tap-Navigation runs here over jumpFrame (see tapZones), not over Pages.
        onPrev = {},
        onNext = {},
        actions = { ReaderModeAction(onToggleMode, "To Paged-Mode switch") },
        // Declarative Tap-Zones (Geometry host-own). E-Ink: links/right = Frame back/before,
        // Center = Overlay. Smartphone: each Zone toggles the Overlay, Drags go to the LazyColumn.
        tapZones = if (eink) {
            ReaderTapZones.HorizontalThirds(
                left = { scope.launch { jumpFrame(-1) } },
                center = { chrome.toggleChrome() },
                right = { scope.launch { jumpFrame(1) } },
            )
        } else {
            ReaderTapZones.HorizontalThirds(
                left = { chrome.toggleChrome() },
                center = { chrome.toggleChrome() },
                right = { chrome.toggleChrome() },
            )
        },
        showTapZoneHints = false,
        footer = { ReaderStatusBar("${listState.firstVisibleItemIndex + 1} / $pageCount", dark = true) },
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = !eink,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(0.dp),
        ) {
            itemsIndexed(
                pages,
                key = { _, img -> "${img.bookRemoteId}-${img.pageKey}" },
            ) { index, pageImage ->
                val request = remember(pageImage) {
                    ImageRequest.Builder(ctx)
                        .data(pageImage)
                        .crossfade(false)
                        .build()
                }
                // As the Picture loads: full Placeholder reserve (so the
                // LazyColumn only visible + next Items composed, no Lade-Storm).
                // After the Load the exact Picture-Ratio per aspectRatio force  -  otherwise
                // would the Item screen-tall and short Pages (Banner/Spacer) appeared
                // centered with black Bar ABOUT/below. (FillWidth alone lets
                // AsyncImage at unbounded Height NOT on the Picture wrap.)
                var aspect by remember(pageImage) { mutableStateOf(0f) }
                FilteredReaderAsyncImage(
                    model = request,
                    contentDescription = "Page ${index + 1}",
                    contentScale = ContentScale.FillWidth,
                    onState = { state ->
                        val size = (state as? AsyncImagePainter.State.Success)?.painter?.intrinsicSize
                        if (size != null && size.isSpecified && size.height > 0f) {
                            aspect = size.width / size.height
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (aspect > 0f) Modifier.aspectRatio(aspect)
                            else Modifier.height(placeholderHeight),
                        ),
                )
            }
        }
    }
}
