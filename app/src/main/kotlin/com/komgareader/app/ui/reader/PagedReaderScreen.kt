package com.komgareader.app.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImagePainter
import coil.imageLoader
import com.komgareader.app.data.coil.ReaderPageImage
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.FilteredReaderAsyncImage
import com.komgareader.domain.model.ReaderKind
import com.komgareader.domain.reader.SpreadSlot
import com.komgareader.domain.reader.buildSpreadSlots
import com.komgareader.domain.reader.slotIndexForPage
import com.komgareader.ui.icons.AppIcons
import coil.request.ImageRequest

@Composable
fun PagedReaderScreen(
    pages: List<ReaderPageImage>,
    initialPage: Int,
    readerKind: ReaderKind,
    bookRemoteId: String,
    sourceId: Long,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    onToggleMode: () -> Unit = {},
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    val requestedPage by viewModel.requestedPage.collectAsState()
    val spreadMode by viewModel.pagedSpreadMode.collectAsState()
    val spreadOffset by viewModel.pagedSpreadOffset.collectAsState()
    val spreadOverride by viewModel.spreadOverride.collectAsState()
    val isRtl by viewModel.isRtl.collectAsState()
    val ctx = LocalContext.current

    val pageCount = pages.size
    if (pageCount == 0) return

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        // AUTO = Doppelseiten nur im Landscape (großer E-Ink-Screen); ON/OFF hart.
        val spreadActive = spreadOverride
            ?: (spreadMode == "ON" || (spreadMode == "AUTO" && landscape))

        // Intrinsic sizes per page, once Coil has decoded the image — used for wide-page
        // (finished double spread) detection. Unknown pages are treated as portrait.
        var pageSizes by remember { mutableStateOf<Map<Int, IntSize>>(emptyMap()) }
        val onPageSize: (Int, IntSize) -> Unit = { idx, size ->
            if (pageSizes[idx] != size) pageSizes = pageSizes + (idx to size)
        }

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

        // Button-Navigation: angeforderte Seite → Slot scrollen
        LaunchedEffect(requestedPage) {
            if (requestedPage >= 0) {
                val slot = slotIndexForPage(slots, requestedPage)
                if (slot != pagerState.currentPage) pagerState.animateScrollToPage(slot)
            }
        }

        // Report page settle for progress tracking (erste Seite des Slots)
        LaunchedEffect(pagerState.currentPage) {
            viewModel.onPageSettled(slots[pagerState.currentPage.coerceIn(0, slots.lastIndex)].firstPage)
        }

        // Prefetch: Seiten der nächsten Slots in Coil-Cache wärmen (streaming-sicher, kein UI-Motion).
        LaunchedEffect(pagerState.currentPage, slots) {
            val loader = ctx.imageLoader
            val current = pagerState.currentPage
            ((current + 1)..(current + 3).coerceAtMost(slots.lastIndex)).forEach { s ->
                slots[s].pages.forEach { idx ->
                    loader.enqueue(ImageRequest.Builder(ctx).data(pages[idx]).build())
                }
            }
        }

        val currentSlot = slots[pagerState.currentPage.coerceIn(0, slots.lastIndex)]
        val title = "${currentSlot.firstPage + 1} / $pageCount"

        ReaderScaffold(
            modifier = Modifier.testTag("reader_paged"),
            chrome = viewModel,
            title = title,
            onBack = onBack,
            onHome = onHome,
            onSettings = onSettings,
            onPrev = {
                val s = (pagerState.currentPage - 1).coerceAtLeast(0)
                viewModel.navigateTo(slots[s.coerceIn(0, slots.lastIndex)].firstPage)
            },
            onNext = {
                val s = (pagerState.currentPage + 1).coerceAtMost(slots.lastIndex)
                viewModel.navigateTo(slots[s].firstPage)
            },
            actions = {
                ReaderModeAction(viewModel::toggleSpreadOverride, "Doppelseiten umschalten")
                ReaderModeAction(onToggleMode, "Zu Webtoon-Modus wechseln")
            },
            footer = { ReaderStatusBar(title, dark = true) },
        ) {
            HorizontalPager(
                state = pagerState,
                reverseLayout = isRtl,
                modifier = Modifier.fillMaxSize(),
            ) { slotIndex ->
                val slot = slots[slotIndex]
                if (slot.pages.size == 1) {
                    PageImage(pageIndex = slot.pages[0], pages = pages, onSize = onPageSize)
                } else {
                    // RTL: erste Seite des Slots steht rechts (LayoutDirection kehrt die Row um).
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        // Reihe zentriert, jede Seite exakt nach ihrem Seitenverhältnis skaliert —
                        // so stoßen die beiden Seiten in der Mitte zusammen (kein schwarzer Balken).
                        Row(
                            Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            slot.pages.forEach { pageIndex ->
                                val size = pageSizes[pageIndex]
                                val aspect = if (size != null && size.height > 0) size.width.toFloat() / size.height else null
                                val modifier = if (aspect != null) {
                                    Modifier.fillMaxHeight().aspectRatio(aspect)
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

private const val MAX_DECODE_PX = 2048 // längste Kante dekodierter Seitenbilder (OOM-Schutz, #1)

/**
 * Einzelne Seite: lädt das Bild (Fit), meldet Fehler und — sobald dekodiert — die intrinsische
 * Größe zurück (Basis für die Wide-Spread-Erkennung im Slot-Plan).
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
            // Decode deckeln: volle Scan-Auflösung kann >200MB pro Seite allozieren (OOM, #1).
            .size(MAX_DECODE_PX, MAX_DECODE_PX)
            .build()
    }
    var failed by remember(pageImage) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        FilteredReaderAsyncImage(
            model = request,
            contentDescription = "Seite ${pageIndex + 1}",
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
