package com.inkleaf.app.ui.reader.webtoon

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.FilteredReaderAsyncImage
import com.inkleaf.app.ui.reader.ReaderScaffold
import com.inkleaf.app.ui.reader.ReaderStatusBar
import com.inkleaf.app.ui.reader.ReadingSessionEffect
import com.inkleaf.domain.model.DisplayMode
import com.inkleaf.domain.model.ImageReaderMode
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.ReaderTapZones
import kotlinx.coroutines.launch

/** Fraction of one screen kept as overlap during a frame jump (≈30%). */
private const val FRAME_OVERLAP = 0.30f

/**
 * Webtoon reader: all chapters seamlessly stacked (FillWidth, full width),
 * always fullscreen. A tap in the center toggles a translucent overlay
 * with a back button on/off — without changing the scroll position.
 *
 * Navigation mode ([webtoonVm.navMode], persisted in settings, device default E-Ink=PAGED /
 * smartphone=SCROLL): PAGED = frame jump of ~1 screen via the **left/right** tap zones and
 * hardware/volume buttons, no free scroll; SCROLL = free finger scroll, taps only toggle
 * the overlay. The overlay action button toggles between the two and shows the current
 * mode as its icon (tap glyph in PAGED, scroll glyph in SCROLL).
 *
 * Overlay/footer run via [ReaderScaffold]; the tap zones are declared via `tapZones`
 * with bespoke actions (E-Ink-gated frame jumps instead of page navigation) — the
 * host thirds geometry stays, only the zone actions differ here.
 *
 * Type-specific state (frame jumps, chrome) comes from the [WebtoonReaderViewModel];
 * progress (onPageVisible) remains a host task.
 */
@Composable
fun WebtoonReaderScreen(
    pages: List<ReaderPageImage>,
    initialPage: Int,
    readerKind: ReaderKind,
    bookRemoteId: String,
    sourceId: Long,
    displayMode: DisplayMode,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    onPageVisible: (Int) -> Unit,
    webtoonVm: WebtoonReaderViewModel = hiltViewModel(),
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage)
    // Only while this screen is composed are the hardware buttons frame jumps.
    DisposableEffect(Unit) {
        webtoonVm.startListening()
        onDispose { webtoonVm.stopListening() }
    }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pageCount = pages.size
    val eink = displayMode == DisplayMode.EINK
    val s = LocalStrings.current
    val storedNavMode by webtoonVm.navMode.collectAsState()
    // Null = device default: E-Ink pages (tap), smartphone scrolls.
    val paged = (storedNavMode ?: if (eink) WebtoonNavMode.PAGED else WebtoonNavMode.SCROLL) == WebtoonNavMode.PAGED

    ReadingSessionEffect(readerKind, bookRemoteId, sourceId, listState.firstVisibleItemIndex)

    // Placeholder height for pages not yet loaded: ≈ one screen. That way each item
    // reserves space before the image arrives — the LazyColumn composes only the visible
    // + next items and doesn't fire hundreds of simultaneous image requests (otherwise
    // a loading storm on long strips).
    val placeholderHeight = LocalConfiguration.current.screenHeightDp.dp

    // Frame jump: ~1 screen height (with overlap). E-Ink without animation; smartphone animated.
    suspend fun jumpFrame(direction: Int) {
        val viewport = listState.layoutInfo.viewportSize.height
        if (viewport <= 0) return
        val delta = direction * viewport * (1f - FRAME_OVERLAP)
        if (eink) listState.scrollBy(delta) else listState.animateScrollBy(delta)
    }

    // Hardware/volume buttons → frame jump
    LaunchedEffect(webtoonVm.frameStep, eink) {
        webtoonVm.frameStep.collect { jumpFrame(it) }
    }

    // Track progress (chapter-accurate in ViewModel).
    LaunchedEffect(listState.firstVisibleItemIndex) {
        onPageVisible(listState.firstVisibleItemIndex)
    }

    ReaderScaffold(
        modifier = Modifier.testTag("reader_webtoon"),
        chrome = webtoonVm,
        title = "${listState.firstVisibleItemIndex + 1} / $pageCount",
        onBack = onBack,
        onHome = onHome,
        onSettings = onSettings,
        // Tap navigation here goes through jumpFrame (see tapZones), not through pages.
        onPrev = {},
        onNext = {},
        // Declarative tap zones (geometry owned by the host). PAGED: left/right frame-jump,
        // center toggles the overlay, no free scroll. SCROLL: no host tap layer at all
        // (tapZones = null, like the comic reader) so nothing can block finger scrolling;
        // a tap on the strip itself toggles the overlay (see the LazyColumn modifier below).
        tapZones = if (paged) {
            ReaderTapZones.HorizontalThirds(
                left = { scope.launch { jumpFrame(-1) } },
                center = { webtoonVm.toggleChrome() },
                right = { scope.launch { jumpFrame(1) } },
            )
        } else {
            null
        },
        actions = {
            IconButton(onClick = { webtoonVm.toggleNavMode(if (paged) WebtoonNavMode.PAGED else WebtoonNavMode.SCROLL) }) {
                Icon(
                    if (paged) AppIcons.Tap else AppIcons.Scroll,
                    contentDescription = s.readerToggleWebtoonNav,
                    tint = androidx.compose.ui.graphics.Color.White,
                )
            }
        },
        showTapZoneHints = false,
        footer = { ReaderStatusBar("${listState.firstVisibleItemIndex + 1} / $pageCount", dark = true) },
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = !paged,
            modifier = Modifier
                .fillMaxSize()
                // SCROLL mode: no host tap layer; a tap on the strip toggles the overlay.
                // detectTapGestures does not consume drags, so finger scrolling stays free.
                .then(
                    if (paged) Modifier
                    else Modifier.pointerInput(Unit) {
                        detectTapGestures { webtoonVm.toggleChrome() }
                    },
                ),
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
                // While the image is loading: reserve the full placeholder height (so the
                // LazyColumn only composes visible + next items, no loading storm).
                // Once loaded, enforce the exact image ratio via aspectRatio — otherwise
                // the item would stay screen-high and short pages (banners/spacers) would show
                // centered with black bars above/below. (FillWidth alone does NOT make
                // AsyncImage wrap to the image height when height is unbounded.)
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
