package com.inkleaf.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import androidx.hilt.navigation.compose.hiltViewModel
import com.inkleaf.app.ui.common.UiErrorText
import com.inkleaf.app.ui.common.snackbar
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.app.ui.components.LoadingIndicator
import com.inkleaf.app.ui.components.LocalContentBottomInset
import com.inkleaf.app.ui.components.SeriesTile
import com.inkleaf.app.ui.components.pagerFlingBehavior
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.Series


@Composable
fun LibraryScreen(
    query: String = "",
    typeFilter: Set<ContentType> = emptySet(),
    downloadedOnly: Boolean = false,
    onOpenSeries: (seriesId: String, sourceId: Long) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val state by viewModel.state.collectAsState()
    val localSeriesIds by viewModel.localSeriesIds.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(s) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is LibraryEvent.DownloadStarted -> s.downloadingChapters(event.count)
                is LibraryEvent.DownloadComplete -> s.downloadComplete
                is LibraryEvent.DownloadError -> event.error.snackbar(s)
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        BrowseTab(
            state = state,
            query = query,
            typeFilter = typeFilter,
            downloadedOnly = downloadedOnly,
            localSeriesIds = localSeriesIds,
            eink = viewModel.eink.collectAsState().value,
            onOpenSeries = onOpenSeries,
            onRefresh = viewModel::refresh,
            onDownload = viewModel::downloadSeries,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

/** Number of columns in the library grid (phone and E-Ink). */
private const val GRID_COLUMNS = 3

/**
 * A [GridCells] implementation that guarantees GridCells.FixedSize behavior while maintaining
 * a minimum px-gap between items. Unlike the stock [GridCells.FixedSize], which under
 * [Arrangement.SpaceEvenly] assigns spacing=0 and computes floor(width/size), this variant
 * ensures that gaps never fall below the provided minGap value.
 *
 * It is stable (matching equals/hashCode on size+minGap) so it can be used as a remember key.
 * The formula mirrors Compose's own FixedSize behavior when used with SpaceEvenly:
 *   count = max(1, floor((availablePx - minGapPx) / (sizePx + minGapPx)))
 * and renders every cell exactly `sizePx` large.
 */
internal class FixedSizeMinGap(
    private val size: Dp,
    private val minGap: Dp,
) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(
        availableSize: Int,
        spacing: Int,
    ): List<Int> {
        // Ensure spacing >= minGap to uphold the minimum gap invariant
        val gap = maxOf(minGap.toPx(), spacing.toFloat()).toInt()
        val cellPx = size.toPx()
        // Count of cells that fit with at least the minimum gap
        val count = if (availableSize <= 0) 1 else maxOf(1, ((availableSize - gap) / (cellPx + gap)).toInt())
        return List(count) { cellPx.toInt() }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FixedSizeMinGap) return false
        return size == other.size && minGap == other.minGap
    }

    override fun hashCode(): Int =
        31 * size.hashCode() + minGap.hashCode()
}

@Composable
private fun BrowseTab(
    state: LibraryUiState,
    query: String,
    typeFilter: Set<ContentType>,
    downloadedOnly: Boolean,
    localSeriesIds: Set<String>,
    eink: Boolean,
    onOpenSeries: (seriesId: String, sourceId: Long) -> Unit,
    onRefresh: () -> Unit,
    onDownload: (Series) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    when (val current = state) {
        is LibraryUiState.NoServer -> {
            Box(modifier, contentAlignment = Alignment.Center) {
                Text(s.libraryEmpty, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
            }
        }
        is LibraryUiState.Loading -> {
            Box(modifier, contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
        }
        is LibraryUiState.Error -> {
            Box(modifier, contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Icon(
                        AppIcons.Library,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    UiErrorText(current.error)
                    EinkOutlinedButton(onClick = onRefresh) { Text(s.retry) }
                }
            }
        }
        is LibraryUiState.Content -> {
            val shown = remember(current.series, query, typeFilter, downloadedOnly, current.effectiveTypes, localSeriesIds) {
                filterSeries(
                    current.series, query, typeFilter,
                    downloadedOnly = downloadedOnly,
                    typeOf = { current.effectiveTypes[it.remoteId] },
                    isDownloaded = { it.remoteId in localSeriesIds },
                )
            }
            if (shown.isEmpty() && typeFilter.isNotEmpty()) {
                Box(modifier, contentAlignment = Alignment.Center) {
                    Text(
                        s.filterTypePlaceholder,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(32.dp),
                    )
                }
            } else if (shown.isEmpty() && downloadedOnly) {
                Box(modifier, contentAlignment = Alignment.Center) {
                    Text(s.filterDownloadedEmpty, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
                }
            } else if (shown.isEmpty() && query.isNotBlank()) {
                Box(modifier, contentAlignment = Alignment.Center) {
                    Text(s.searchNoResults, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
                }
            } else {
                if (eink) {
                    // E-Ink (#21): Pages instead of animated scroll — HorizontalPager over
                    // grid pages, swiping pages without ghosting. The page size is not
                    // fixed 3x6: 2:3 tiles require about 1.5x the column width per row, so
                    // column and row counts are derived from measured dimensions to ensure
                    // no tile gets cropped.
                    // Refactor D8: unified geometry calculation used by both orientations.
                    BoxWithConstraints(modifier) {
                        val spacing = 4.dp
                        val bottomInset = LocalContentBottomInset.current + 4.dp
                        val layout = LibraryGridCalculator().calculate(
                            maxWidth = maxWidth,
                            maxHeight = maxHeight,
                            bottomInset = bottomInset,
                        )
                        val pages = shown.chunked(layout.rows * layout.columns)

                        val pagerState = rememberPagerState { pages.size.coerceAtLeast(1) }
                        HorizontalPager(
                            state = pagerState,
                            // E-Ink: Seitenwechsel snappen sofort statt Feder-Animation.
                            flingBehavior = pagerFlingBehavior(pagerState, eink),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = bottomInset),
                        ) { pageIndex ->
                            LazyVerticalGrid(
                                columns = FixedSizeMinGap(layout.cellWidth, spacing),
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalArrangement = Arrangement.SpaceEvenly,
                                userScrollEnabled = false,
                            ) {
                                items(pages[pageIndex]) { series ->
                                    SeriesTile(
                                        series = series,
                                        isLocal = series.remoteId in localSeriesIds,
                                        onClick = { onOpenSeries(series.remoteId, series.sourceId) },
                                        onLongClick = { onDownload(series) },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(GRID_COLUMNS),
                        // No padding at top — covers connect directly to the TopBar. Space at bottom is
                        // reserved for the overlaying menu bar so the last row stays free;
                        // the grid fills to the bottom edge and appears behind the bar.
                        modifier = modifier.padding(horizontal = 4.dp),
                        contentPadding = PaddingValues(bottom = LocalContentBottomInset.current + 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(shown) { series ->
                            SeriesTile(
                                series = series,
                                isLocal = series.remoteId in localSeriesIds,
                                onClick = { onOpenSeries(series.remoteId, series.sourceId) },
                                onLongClick = { onDownload(series) },
                            )
                        }
                    }
                }
            }
        }
    }
}
