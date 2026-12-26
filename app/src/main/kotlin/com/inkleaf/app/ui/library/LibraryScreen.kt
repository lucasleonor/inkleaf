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

/** Spalten des Bibliotheks-Rasters (Telefon und E-Ink). */
private const val GRID_COLUMNS = 3

/**
 * Breite einer Rasterzelle: verfügbare Grid-Breite minus der Spalten-Zwischenräume, geteilt durch
 * die Spaltenzahl. Mindestens 1.dp, damit die Rechnung auf extrem schmalen Displays nicht kippt.
 */
internal fun einkCellWidth(gridWidth: Dp, columns: Int, spacing: Dp): Dp =
    ((gridWidth - spacing * (columns - 1)) / columns).coerceAtLeast(1.dp)

/**
 * Anzahl der Reihen, die in die verfügbare Höhe passen: Kacheln sind 2:3 (Höhe = Breite * 3/2),
 * dazu kommt pro Reihe der Reihenabstand. Mindestens 1 — eine E-Ink-Seite darf nie leer ausfallen.
 */
internal fun einkRowsForHeight(availableHeight: Dp, cellWidth: Dp, spacing: Dp): Int {
    val rowHeight = cellWidth * 3f / 2f + spacing
    if (rowHeight <= 0.dp) return 1
    return (availableHeight / rowHeight).toInt().coerceAtLeast(1)
}

/**
 * Spaltenzahl des E-Ink-Rasters: mindestens [minColumns], im Querformat aber so viele, dass
 * mindestens eine 2:3-Reihe in [availableHeight] passt — sonst wären die Cover unten
 * abgeschnitten (Zelle breiter als maxCellWidth => Reihenhöhe > availableHeight).
 */
internal fun einkGridColumns(gridWidth: Dp, availableHeight: Dp, spacing: Dp, minColumns: Int): Int {
    val maxCellWidth = (availableHeight - spacing) / 1.5f
    if (maxCellWidth <= 0.dp) return minColumns
    var columns = minColumns
    while (columns < 10 && einkCellWidth(gridWidth, columns, spacing) > maxCellWidth) columns++
    return columns
}

/**
 * Porträt-Zellbreite: genau dieselbe wie im Hochformat, abgeleitet aus der kürzeren Seite
 * abzgl. Pager-Rand und Seitenabstände. Entspricht `einkCellWidth(portraitRefWidth - pagePadding, columns, spacing)`.
 */
internal fun portraitCellWidth(portraitRefWidth: Dp, pagePadding: Dp, columns: Int, spacing: Dp): Dp =
    einkCellWidth(portraitRefWidth - pagePadding, columns, spacing)

/**
 * Anzahl der Spalten im Querformat, wenn die Zellbreite exakt die Porträtbreite beibehält:
 * `floor(gridWidth / cellWidth).coerceAtLeast(1)`. Unter `Arrangement.SpaceEvenly` wird der
 * verbleibende Platz gleichmäßig auf alle Ränder (inkl. Page-Rand) verteilt.
 */
internal fun landscapeColumnsForCell(gridWidth: Dp, cellWidth: Dp): Int =
    (gridWidth / cellWidth).toInt().coerceAtLeast(1)

/**
 * Prüft, ob eine Rasterzelle der Porträtgröße (2:3) inkl. eines Abstands in die verfügbare
 * Seitenhöhe passt: `cellWidth * 3/2 + spacing <= availableHeight`. Falls nicht, wird
 * der D3-Fallback (Legacy-E-Ink-Spaltenwachstum) verwendet, damit keine unvollständigen
 * Reihen unten abgeschnitten werden.
 */
internal fun einkCellFitsHeight(cellWidth: Dp, availableHeight: Dp, spacing: Dp): Boolean =
    cellWidth * 3f / 2f + spacing <= availableHeight

/**
 * Layout descriptor returned by [libraryGridLayout].
 * Contains the calculated cell width, column count, and row count for an E-Ink grid page.
 */
internal data class LibraryGridLayout(
    val cellWidth: Dp,
    val columns: Int,
    val rows: Int,
)

/**
 * Calculates a unified grid layout for both portrait and landscape orientations.
 * The portrait width (shorter side) anchors the cell size, which is then clamped
 * to ensure rows fit in any orientation without cropping.
 *
 * Portrait rendering stays pixel-identical to pre-feature behavior.
 * Landscape (and portrait in portrait orientation) uses SpaceEvenly distribution.
 *
 * @param maxWidth The maximum available width constraint from BoxWithConstraints
 * @param maxHeight The maximum available height constraint from BoxWithConstraints
 * @param bottomInset Bottom inset for the SafeArea (navigation bar)
 * @param spacing The spacing between grid cells and outer edges
 * @param portraitColumns Number of columns in portrait orientation (typically 3)
 */
internal fun libraryGridLayout(
    maxWidth: Dp,
    maxHeight: Dp,
    bottomInset: Dp,
    spacing: Dp,
    portraitColumns: Int,
): LibraryGridLayout {
    // Portrait width is the shorter dimension
    val portraitWidth = minOf(maxWidth, maxHeight)
    // Ideal cell size based on portrait layout formula: (width - (n+1)*spacing) / n
    val totalSpacing = spacing * (portraitColumns + 1)
    val idealCellWidthValue = portraitWidth.value - totalSpacing.value
    val idealCell = if (idealCellWidthValue <= 0f) 0.dp else (idealCellWidthValue / portraitColumns).dp
    
    // Max cell size based on height constraint: available height for row must fit at 2:3 aspect
    val rowMaxHeight = (portraitWidth - bottomInset - spacing) / (3f / 2f)
    val maxCell = minOf(idealCell, rowMaxHeight).coerceAtLeast(1.dp)
    
    // Fit as many columns as possible with the calculated cell width
    val columnsFit = ((maxWidth - spacing) / (maxCell + spacing)).toInt()
    val columns = maxOf(1, columnsFit)
    
    // Fit as many full rows as possible without cropping
    val rowHeight = maxCell * (3f / 2f) + spacing
    val rowsFit = ((maxHeight - bottomInset - spacing) / rowHeight).toInt()
    val rows = maxOf(1, rowsFit)
    
    return LibraryGridLayout(maxCell, columns, rows)
}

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
                    // E-Ink (#21): Seiten statt animiertem Scroll — HorizontalPager über
                    // Rasterseiten, Wischen blättert ohne Ghosting. Die Seitengröße ist nicht
                    // fix 3x6: 2:3-Kacheln brauchen pro Reihe ~1,5x die Spaltenbreite, also
                    // werden Spalten- und Reihenzahl aus gemessenen Maßen abgeleitet, damit
                    // keine Kachel abgeschnitten wird.
                    // Refactor D8: unified geometry calculation used by both orientations.
                    BoxWithConstraints(modifier) {
                        val spacing = 4.dp
                        val bottomInset = LocalContentBottomInset.current + 4.dp
                        val layout = libraryGridLayout(
                            maxWidth = maxWidth,
                            maxHeight = maxHeight,
                            bottomInset = bottomInset,
                            spacing = spacing,
                            portraitColumns = GRID_COLUMNS,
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
                        // Oben kein Padding — Cover schließen direkt an die TopBar an. Unten der von der
                        // überlagernden Menubar reservierte Freiraum, damit die letzte Reihe frei steht;
                        // das Grid selbst füllt bis zur Unterkante und scheint hinter der Bar durch.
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
