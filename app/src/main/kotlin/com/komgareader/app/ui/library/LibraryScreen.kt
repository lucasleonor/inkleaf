package com.komgareader.app.ui.library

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
import com.komgareader.app.ui.common.UiErrorText
import com.komgareader.app.ui.common.snackbar
import com.komgareader.app.ui.components.EinkOutlinedButton
import com.komgareader.app.ui.components.LoadingIndicator
import com.komgareader.app.ui.components.LocalContentBottomInset
import com.komgareader.app.ui.components.SeriesTile
import com.komgareader.ui.icons.AppIcons
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.Series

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
                    // wird die Reihenzahl aus der gemessenen Höhe abgeleitet, damit keine
                    // Reihe abgeschnitten (und unbedienbar) wird.
                    BoxWithConstraints(modifier) {
                        val spacing = 4.dp
                        val bottomInset = LocalContentBottomInset.current + 4.dp
                        // Der Pager liegt mit 4.dp horizontalem Padding in diesem Constraints-Block.
                        val cellWidth = einkCellWidth(maxWidth - 8.dp, GRID_COLUMNS, spacing)
                        val rows = einkRowsForHeight(maxHeight - bottomInset, cellWidth, spacing)
                        val pages = shown.chunked(rows * GRID_COLUMNS)
                        val pagerState = rememberPagerState { pages.size.coerceAtLeast(1) }
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                            contentPadding = PaddingValues(bottom = bottomInset),
                        ) { pageIndex ->
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(GRID_COLUMNS),
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                                verticalArrangement = Arrangement.spacedBy(spacing),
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

