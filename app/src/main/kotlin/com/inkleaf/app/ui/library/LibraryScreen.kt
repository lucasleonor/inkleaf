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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

private data class EinkPageLayout(
    val columns: Int,
    val cellWidth: Dp,
    val rows: Int,
    val pages: List<List<Series>>,
    val legacy: Boolean,
    val pagerHorizontalPadding: Dp,
    val verticalSpaceEvenly: Boolean,
)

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
                    BoxWithConstraints(modifier) {
                        val spacing = 4.dp
                        val bottomInset = LocalContentBottomInset.current + 4.dp
                        val portraitRefWidth = minOf(maxWidth, maxHeight)

                        // Portrait vs. Landscape branch (Plan 2026-12-26, D3–D6)
                        val layout = when {
                            maxWidth <= maxHeight -> {
                                // D5: Portrait, pixel-identisch zur aktuellen Implementierung
                                val gridWidth = maxWidth - 8.dp
                                val availableHeight = maxHeight - bottomInset
                                val columns = einkGridColumns(gridWidth, availableHeight, spacing, GRID_COLUMNS)
                                val cellWidth = einkCellWidth(gridWidth, columns, spacing)
                                val rows = einkRowsForHeight(availableHeight, cellWidth, spacing)
                                val pages = shown.chunked(rows * columns)
                                EinkPageLayout(columns, cellWidth, rows, pages, legacy = true, pagerHorizontalPadding = 4.dp, verticalSpaceEvenly = true)
                            }
                            einkCellFitsHeight(
                                portraitCellWidth(portraitRefWidth, 8.dp, GRID_COLUMNS, spacing),
                                maxHeight - bottomInset,
                                spacing
                            ) -> {
                                // D4: Querformat-Hauptpfad: exakte Porträt-Zellgröße, so viele Spalten wie passen
                                val cell = portraitCellWidth(portraitRefWidth, 8.dp, GRID_COLUMNS, spacing)
                                val gridWidth = maxWidth // in landscape the pager horizontal padding is 0, so grid gets full width
                                val columns = landscapeColumnsForCell(gridWidth, cell)
                                val rows = einkRowsForHeight(maxHeight - bottomInset, cell, spacing)
                                val pages = shown.chunked(rows * columns)
                                EinkPageLayout(columns, cell, rows, pages, legacy = false, pagerHorizontalPadding = 0.dp, verticalSpaceEvenly = true)
                            }
                            else -> {
                                // D3: Degenerierter Randfall: eine Porträt-Reihe passt nicht in die Höhe → Legacy
                                val gridWidth = maxWidth - 8.dp
                                val availableHeight = maxHeight - bottomInset
                                val columns = einkGridColumns(gridWidth, availableHeight, spacing, GRID_COLUMNS)
                                val cellWidth = einkCellWidth(gridWidth, columns, spacing)
                                val rows = einkRowsForHeight(availableHeight, cellWidth, spacing)
                                val pages = shown.chunked(rows * columns)
                                EinkPageLayout(columns, cellWidth, rows, pages, legacy = true, pagerHorizontalPadding = 4.dp, verticalSpaceEvenly = false)
                            }
                        }

                        val pagerState = rememberPagerState { layout.pages.size.coerceAtLeast(1) }
                        HorizontalPager(
                            state = pagerState,
                            // E-Ink: Seitenwechsel snappen sofort statt Feder-Animation.
                            flingBehavior = pagerFlingBehavior(pagerState, eink),
                            modifier = Modifier.fillMaxSize().padding(horizontal = layout.pagerHorizontalPadding),
                            contentPadding = PaddingValues(bottom = bottomInset),
                        ) { pageIndex ->
                            LazyVerticalGrid(
                                columns = if (layout.legacy) {
                                    GridCells.Fixed(layout.columns)
                                } else {
                                    GridCells.FixedSize(layout.cellWidth)
                                },
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = if (layout.legacy) {
                                    Arrangement.spacedBy(spacing)
                                } else {
                                    Arrangement.SpaceEvenly
                                },
                                verticalArrangement = if (layout.verticalSpaceEvenly) {
                                    Arrangement.SpaceEvenly
                                } else {
                                    Arrangement.spacedBy(spacing)
                                },
                                userScrollEnabled = false,
                            ) {
                                items(layout.pages[pageIndex]) { series ->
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

