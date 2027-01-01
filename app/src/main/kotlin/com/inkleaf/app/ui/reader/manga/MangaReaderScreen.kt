package com.inkleaf.app.ui.reader.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil.compose.AsyncImagePainter
import coil.imageLoader
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.FilteredReaderAsyncImage
import com.inkleaf.app.ui.components.goToPage
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.app.ui.components.pagerFlingBehavior
import com.inkleaf.app.ui.reader.ReaderModeAction
import com.inkleaf.app.ui.reader.readerOverlayScrim
import com.inkleaf.app.ui.reader.ReaderScaffold
import com.inkleaf.app.ui.reader.ReaderViewModel
import com.inkleaf.app.ui.reader.ReadingSessionEffect
import com.inkleaf.domain.model.ImageReaderMode
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.domain.reader.buildSpreadSlots
import com.inkleaf.domain.reader.slotIndexForPage
import com.inkleaf.domain.reader.SpreadSlot
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.ReaderTapZones
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collect

@Composable
fun MangaReaderScreen(
    pages: List<ReaderPageImage>,
    initialPage: Int,
    readerKind: ReaderKind,
    bookRemoteId: String,
    sourceId: Long,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
    mangaVm: MangaReaderViewModel = hiltViewModel(),
) {
    val requestedPage by viewModel.requestedPage.collectAsState()
    val spreadMode by mangaVm.spreadMode.collectAsState()
    val spreadOffset by mangaVm.spreadOffset.collectAsState()
    val spreadModeOverride by mangaVm.spreadModeOverride.collectAsState()
    val isRtl by viewModel.isRtl.collectAsState()
    val ctx = LocalContext.current
    val s = LocalStrings.current
    val eink = LocalEinkMode.current

    val pageCount = pages.size
    if (pageCount == 0) return

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        // AUTO = spreads only in landscape; ON/OFF are hard.
        val effectiveSpreadMode = spreadModeOverride ?: spreadMode
        val spreadActive = effectiveSpreadMode == "ON" || (effectiveSpreadMode == "AUTO" && landscape)

        // Intrinsic sizes per page, once Coil has decoded the image — used for wide-page
        // (finished double spread) detection. Unknown pages are treated as portrait.
        var pageSizes by remember { mutableStateOf<Map<Int, IntSize>>(emptyMap()) }
        val onPageSize: (Int, IntSize) -> Unit = { idx, size ->
            if (pageSizes[idx] != size) pageSizes = pageSizes + (idx to size)
        }

        // Current page (first page of the current slot), tracked across slot-plan recomputes
        // so a late wide-page detection or a spread toggle never skips a page.
        var currentPage by remember { mutableStateOf(initialPage) }

        val slots = remember(spreadActive, spreadOffset, pageSizes, pageCount) {
            if (spreadActive) {
                buildSpreadSlots(
                    pageCount,
                    isWide = { idx -> pageSizes[idx]?.let { it.width > it.height } == true },
                    offset = spreadOffset,
                )
            } else {
                (0 until pageCount).map { SpreadSlot(listOf(it)) }
            }
        }

        val pagerState = rememberPagerState(
            initialPage = slotIndexForPage(slots, initialPage).coerceIn(0, slots.lastIndex),
        ) { slots.size }

        ReadingSessionEffect(readerKind, bookRemoteId, sourceId, slots[pagerState.currentPage.coerceIn(0, slots.lastIndex)].firstPage)

        // Button navigation: scroll to the slot of the requested page. Hardware buttons emit
        // raw page indices (_currentPage + 1), so a request landing inside the current 2-page
        // slot must step to the next slot — otherwise the press is dead (only _currentPage moves).
        LaunchedEffect(requestedPage) {
            if (requestedPage >= 0) {
                val current = pagerState.currentPage.coerceIn(0, slots.lastIndex)
                val slot = slotIndexForPage(slots, requestedPage)
                val target = when {
                    slot != current -> slot
                    requestedPage > slots[current].firstPage -> (current + 1).coerceAtMost(slots.lastIndex)
                    else -> current
                }
                // E-Ink: jump straight to the page without animation (scrollToPage instead of animateScrollToPage).
                if (target != current) pagerState.goToPage(target, eink)
            }
        }

        // Report page settle for progress tracking (first page of the slot)
        LaunchedEffect(pagerState.currentPage) {
            val slot = pagerState.currentPage.coerceIn(0, slots.lastIndex)
            val page = slots[slot].firstPage
            currentPage = page
            viewModel.updateEdgeState(atStart = slot == 0, atEnd = slot == slots.lastIndex)
            viewModel.onPageSettled(page)
        }

        // Slot plan changed (spread toggle, wide page detected after decode): keep the user on
        // the same page instead of letting the slot index point at a different slot.
        LaunchedEffect(slots) {
            val cur = pagerState.currentPage.coerceIn(0, slots.lastIndex)
            viewModel.updateEdgeState(atStart = cur == 0, atEnd = cur == slots.lastIndex)
            val target = slotIndexForPage(slots, currentPage)
            if (target != pagerState.currentPage) pagerState.scrollToPage(target)
        }

        // Swipe attempt at the edge (#18): if a scroll session ends without a page change while
        // the pager sits on the last/first slot, that was a forward/backward attempt —
        // tap zones and buttons go through prevSlot/nextSlot or updateEdgeState.
        LaunchedEffect(pagerState, slots) {
            var scrolled = false
            var pageAtScrollStart = pagerState.currentPage
            snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
                if (scrolling) {
                    scrolled = true
                    pageAtScrollStart = pagerState.currentPage
                } else if (scrolled) {
                    scrolled = false
                    val cur = pagerState.currentPage.coerceIn(0, slots.lastIndex)
                    if (cur == pageAtScrollStart) {
                        if (cur == slots.lastIndex) viewModel.requestNextAtEnd()
                        if (cur == 0) viewModel.requestPreviousAtStart()
                    }
                }
            }
        }

        // Prefetch: warm the next slots' pages in the Coil cache (streaming-safe, no UI motion).
        LaunchedEffect(pagerState.currentPage, slots) {
            val loader = ctx.imageLoader
            val current = pagerState.currentPage
            ((current + 1)..(current + 3).coerceAtMost(slots.lastIndex)).forEach { s ->
                slots[s].pages.forEach { idx ->
                    // Same decode cap as the display path: without a size Coil decodes at
                    // full scan resolution (>200MB per page, OOM, #1).
                    loader.enqueue(
                        ImageRequest.Builder(ctx)
                            .data(pages[idx])
                            .size(MAX_DECODE_PX, MAX_DECODE_PX)
                            .build()
                    )
                }
            }
        }

        val currentSlot = slots[pagerState.currentPage.coerceIn(0, slots.lastIndex)]
        val title = "${currentSlot.firstPage + 1} / $pageCount"

        // Slot-aware prev/next: navigate to the first page of the neighbouring slot. At the
        // edge (first/last slot) the tap is a book change or a warning (#18).
        val prevSlot = {
            if (pagerState.currentPage <= 0) viewModel.requestPreviousAtStart()
            else {
                val s = pagerState.currentPage - 1
                viewModel.navigateTo(slots[s.coerceIn(0, slots.lastIndex)].firstPage)
            }
        }
        val nextSlot = {
            if (pagerState.currentPage >= slots.lastIndex) viewModel.requestNextAtEnd()
            else {
                val s = pagerState.currentPage + 1
                viewModel.navigateTo(slots[s].firstPage)
            }
        }

        ReaderScaffold(
            modifier = Modifier.testTag("reader_paged"),
            chrome = mangaVm,
            title = title,
            onBack = onBack,
            onHome = onHome,
            onSettings = onSettings,
            onPrev = prevSlot,
            onNext = nextSlot,
            actions = {
                val spreadIcon = when (effectiveSpreadMode) {
                    "ON" -> AppIcons.Spread
                    "AUTO" -> AppIcons.SpreadAuto
                    else -> AppIcons.SpreadSingle
                }
                ReaderModeAction({ mangaVm.cycleSpreadMode(effectiveSpreadMode) }, s.readerToggleSpread, icon = spreadIcon)
            },
            // RTL: the pager uses reverseLayout (slot 0 on the RIGHT), so the next spread is
            // physically on the LEFT — swap the tap zones so taps follow the pager. The hint
            // arrows are drawn LTR-only, so they are suppressed in RTL instead of mirrored.
            tapZones = pagedTapZones(isRtl, prev = prevSlot, center = mangaVm::toggleChrome, next = nextSlot),
            showTapZoneHints = !isRtl,
            footer = {
            val s = LocalStrings.current
            val prevPage by viewModel.previousPage.collectAsState()
            val prev = prevPage
            // Mirror the drag locally, commit only on release — otherwise every tick starts a
            // new pager animation and every intermediate page fires pushProgress.
            // On E-Ink the tick only lands in `pendingValue` (read only in event callbacks, no
            // recompose/redraw per tick — no ghosting while scrubbing); commit on release/tap.
            val interactionSource = remember { MutableInteractionSource() }
            val dragging by interactionSource.collectIsDraggedAsState()
            // The slider works in page space, not slot space: with spreads active one slot is
            // two pages — a slot index used as the page number lands on a different page after
            // every jump and the slider drifts out of sync.
            var sliderValue by remember { mutableStateOf(currentPage.toFloat()) }
            var pendingValue by remember { mutableStateOf(currentPage.toFloat()) }
            LaunchedEffect(pagerState.currentPage, slots) {
                if (!dragging) {
                    val page = slots[pagerState.currentPage.coerceIn(0, slots.lastIndex)].firstPage.toFloat()
                    sliderValue = page
                    pendingValue = page
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(readerOverlayScrim(Color.Black, 0.6f)),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val shownPage = (if (eink) pendingValue else sliderValue).roundToInt()
                    Text("${shownPage + 1} / $pageCount", color = Color.White)
                    Slider(
                        value = sliderValue,
                        onValueChange = {
                            pendingValue = it
                            if (!eink) sliderValue = it
                        },
                        onValueChangeFinished = {
                            val target = if (eink) pendingValue else sliderValue
                            sliderValue = target
                            pendingValue = target
                            viewModel.jumpToPage(target.roundToInt(), pageCount)
                        },
                        valueRange = 0f..(pageCount - 1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.4f),
                        ),
                        interactionSource = interactionSource,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                }
                if (prev != null) {
                    Text(
                        s.readerBackToPage(prev + 1),
                        color = Color.White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.restorePreviousPage(pageCount) }
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                            .semantics { role = Role.Button },
                    )
                }
            }
        },
        ) {
            HorizontalPager(
                state = pagerState,
                reverseLayout = isRtl,
                // E-Ink: swipes snap straight to the target page (no animated settle/ghosting).
                flingBehavior = pagerFlingBehavior(pagerState, eink),
                modifier = Modifier.fillMaxSize(),
            ) { slotIndex ->
                val slot = slots[slotIndex]
                if (slot.pages.size == 1) {
                    PageImage(pageIndex = slot.pages[0], pages = pages, onSize = onPageSize)
                } else {
                    // RTL: first page of the slot sits on the right (LayoutDirection mirrors the row).
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        // Centered row; the PAIR is fit, not each half: one shared height for
                        // both pages (H = min(maxHeight, maxWidth / sum(aspects))), so
                        // mismatched page sizes letterbox symmetrically instead of barring
                        // only the shorter page (#56).
                        val screenHeight = maxHeight
                        val aspects = slot.pages.map { pageIndex ->
                            val size = pageSizes[pageIndex]
                            if (size != null && size.height > 0) size.width.toFloat() / size.height else null
                        }
                        val sharedHeight = if (aspects.all { it != null }) {
                            minOf(screenHeight.value, maxWidth.value / aspects.sumOf { it!!.toDouble() }.toFloat())
                        } else {
                            screenHeight.value
                        }
                        Row(
                            Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            slot.pages.forEachIndexed { i, pageIndex ->
                                val aspect = aspects[i]
                                val modifier = if (aspect != null) {
                                    Modifier.size((sharedHeight * aspect).dp, sharedHeight.dp)
                                } else {
                                    Modifier.fillMaxSize().weight(1f)
                                }
                                Box(modifier) {
                                    PageImage(pageIndex = pageIndex, pages = pages, onSize = onPageSize)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_DECODE_PX = 2048 // longest edge of decoded page images (OOM guard, #1)

/** Largest w×h with w/h = [aspect] that fits into [availW]×[availH] (all in dp). */
internal fun fitPageSize(availW: Float, availH: Float, aspect: Float): Pair<Float, Float> {
    val h = minOf(availH, availW / aspect)
    return (h * aspect) to h
}

/**
 * Tap zones for the paged reader. In RTL the pager runs with `reverseLayout`, so slot 0 sits on
 * the RIGHT and higher slots extend to the LEFT — the next spread is physically on the left.
 * The left screen zone must therefore fire [next] (and the right one [prev]); otherwise tap
 * navigation runs backwards for RTL manga, contradicting both the reversed pager and the
 * hardware buttons (PAGE_NEXT emits +1, rendered leftward).
 */
internal fun pagedTapZones(
    isRtl: Boolean,
    prev: () -> Unit,
    center: () -> Unit,
    next: () -> Unit,
): ReaderTapZones.HorizontalThirds =
    if (isRtl) {
        ReaderTapZones.HorizontalThirds(left = next, center = center, right = prev)
    } else {
        ReaderTapZones.HorizontalThirds(left = prev, center = center, right = next)
    }

/**
 * Single page: loads the image (fit), reports errors and — once decoded — its intrinsic
 * size (basis for wide-spread detection in the slot plan).
 */
@Composable
private fun PageImage(
    pageIndex: Int,
    pages: List<ReaderPageImage>,
    onSize: (Int, IntSize) -> Unit,
) {
    val ctx = LocalContext.current
    val pageImage = pages[pageIndex]
    val request = remember(pageImage) {
        ImageRequest.Builder(ctx)
            .data(pageImage)
            .crossfade(false)
            // Cap decode: full scan resolution can allocate >200MB per page (OOM, #1).
            .size(MAX_DECODE_PX, MAX_DECODE_PX)
            .build()
    }
    var failed by remember(pageImage) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        FilteredReaderAsyncImage(
            model = request,
            contentDescription = "Page ${pageIndex + 1}",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            onState = { state ->
                failed = state is AsyncImagePainter.State.Error
                if (state is AsyncImagePainter.State.Success) {
                    val size = state.painter.intrinsicSize
                    if (size.width > 0 && size.height > 0) onSize(pageIndex, IntSize(size.width.toInt(), size.height.toInt()))
                }
            },
        )
        if (failed) ReaderPageError()
    }
}

/**
 * Centered failure message shown over the (black) reader background when a page image cannot
 * be loaded — most often a server-side error. Static (no motion) so it is E-Ink-safe; light
 * foreground for contrast on the dark reader surface.
 */
@Composable
private fun ReaderPageError() {
    val s = LocalStrings.current
    Column(
        modifier = Modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = AppIcons.Info,
            contentDescription = null,
            tint = Color.White,
        )
        Text(
            text = s.readerPageError,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
