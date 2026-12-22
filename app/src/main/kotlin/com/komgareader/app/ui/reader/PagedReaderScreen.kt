package com.komgareader.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImagePainter
import coil.imageLoader
import com.komgareader.app.data.coil.ReaderPageImage
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.FilteredReaderAsyncImage
import com.komgareader.app.ui.components.LocalEinkMode
import com.komgareader.ui.icons.AppIcons
import coil.request.ImageRequest
import com.komgareader.domain.model.ReaderKind
import kotlin.math.roundToInt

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
    val ctx = LocalContext.current

    val pageCount = pages.size
    if (pageCount == 0) return

    val pagerState = rememberPagerState(initialPage = initialPage) { pageCount }

    ReadingSessionEffect(readerKind, bookRemoteId, sourceId, pagerState.currentPage)

    // Button-Navigation: angeforderte Seite vom ViewModel scrollen
    LaunchedEffect(requestedPage) {
        if (requestedPage >= 0 && requestedPage != pagerState.currentPage) {
            pagerState.animateScrollToPage(requestedPage)
        }
    }

    // Report page settle for progress tracking
    LaunchedEffect(pagerState.currentPage) {
        viewModel.onPageSettled(pagerState.currentPage)
    }

    // Prefetch: warm the next few pages into Coil's cache so a streamed source (OPDS-PSE,
    // Komga) serves the next page-turn from cache instead of a fresh network round-trip.
    // Pure decode/cache work — no UI motion, so E-Ink-safe (no gating needed).
    LaunchedEffect(pagerState.currentPage, pageCount) {
        val loader = ctx.imageLoader
        prefetchIndices(pagerState.currentPage, pageCount).forEach { idx ->
            loader.enqueue(ImageRequest.Builder(ctx).data(pages[idx]).build())
        }
    }

    ReaderScaffold(
        modifier = Modifier.testTag("reader_paged"),
        chrome = viewModel,
        title = "${pagerState.currentPage + 1} / $pageCount",
        onBack = onBack,
        onHome = onHome,
        onSettings = onSettings,
        onPrev = { viewModel.navigateTo((pagerState.currentPage - 1).coerceAtLeast(0)) },
        onNext = { viewModel.navigateTo((pagerState.currentPage + 1).coerceAtMost(pageCount - 1)) },
        actions = { ReaderModeAction(onToggleMode, "Zu Webtoon-Modus wechseln") },
        footer = {
            val s = LocalStrings.current
            val prevPage by viewModel.previousPage.collectAsState()
            val prev = prevPage
            val eink = LocalEinkMode.current
            // Drag nur lokal spiegeln, erst beim Loslassen springen — sonst startet jeder
            // Tick eine neue Pager-Animation und jede Zwischenseite feuert pushProgress.
            // Auf E-Ink landet der Tick nur in `pendingValue` (nur in Event-Callbacks gelesen,
            // kein Recompose/Redraw des Thumbs pro Tick — kein Ghosting beim Scrubben);
            // Commit erst bei Release/Tap.
            val interactionSource = remember { MutableInteractionSource() }
            val dragging by interactionSource.collectIsDraggedAsState()
            var sliderValue by remember { mutableStateOf(pagerState.currentPage.toFloat()) }
            var pendingValue by remember { mutableStateOf(pagerState.currentPage.toFloat()) }
            // Re-Sync mit dem Pager nur, wenn gerade nicht gezogen wird — sonst würde ein
            // zwischenzeitlich gesettelter Seitenwechsel den Thumb unter dem Finger zurücksetzen.
            LaunchedEffect(pagerState.currentPage) {
                if (!dragging) sliderValue = pagerState.currentPage.toFloat()
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(readerOverlayScrim(Color.Black, 0.6f)),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${pagerState.currentPage + 1} / $pageCount", color = Color.White)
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
                        // Footer-Scrim ist auf E-Ink deckend schwarz — Daumen/aktiver Track
                        // explizit weiß wie die übrigen Footer-Texte (sonst schwarz auf schwarz).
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
            modifier = Modifier.fillMaxSize(),
        ) { pageIndex ->
            val pageImage = pages[pageIndex]
            val request = remember(pageImage) {
                ImageRequest.Builder(ctx)
                    .data(pageImage)
                    .crossfade(false)
                    .build()
            }
            // Track the load result so a failed page (e.g. server 500) shows a message
            // instead of a silent black screen.
            var failed by remember(pageImage) { mutableStateOf(false) }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                FilteredReaderAsyncImage(
                    model = request,
                    contentDescription = "Seite ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    onState = { failed = it is AsyncImagePainter.State.Error },
                )
                if (failed) ReaderPageError()
            }
        }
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
