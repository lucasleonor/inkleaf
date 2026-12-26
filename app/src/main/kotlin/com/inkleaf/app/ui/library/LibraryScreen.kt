package com.inkleaf.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.clipToBounds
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
    val gridPreset by viewModel.gridPreset.collectAsState()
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
            gridPreset = gridPreset,
            onOpenSeries = onOpenSeries,
            onRefresh = viewModel::refresh,
            onDownload = viewModel::downloadSeries,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

/**
 * Breite einer Rasterzelle: verfügbare Grid-Breite minus der Spalten-Zwischenräume, geteilt durch
 * die Spaltenzahl. Mindestens 1.dp, damit die Rechnung auf extrem schmalen Displays nicht kippt.
 */
internal fun einkCellWidth(gridWidth: Dp, columns: Int, spacing: Dp): Dp =
    ((gridWidth - spacing * (columns - 1)) / columns).coerceAtLeast(1.dp)

/**
 * Höhe einer Rasterzelle, damit exakt [rows] Reihen in die verfügbare Höhe passen: verfügbare
 * Höhe minus der Reihenabstände, geteilt durch die Reihenzahl. Mindestens 1.dp. Zusammen mit
 * [einkCellWidth] füllt das Preset-Raster die Seite exakt aus — keine abgeschnittene Reihe,
 * kein Leerraum unten (#60).
 */
internal fun einkCellHeight(availableHeight: Dp, rows: Int, spacing: Dp): Dp =
    ((availableHeight - spacing * (rows - 1)) / rows).coerceAtLeast(1.dp)

@Composable
private fun BrowseTab(
    state: LibraryUiState,
    query: String,
    typeFilter: Set<ContentType>,
    downloadedOnly: Boolean,
    localSeriesIds: Set<String>,
    eink: Boolean,
    gridPreset: GridPreset = GridPreset.DEFAULT,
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
                    // Rasterseiten, Wischen blättert ohne Ghosting. Das Preset (#60) legt fest,
                    // wie viele Kacheln entlang der kurzen bzw. langen Geräteseite liegen
                    // (Hochformat: Spalten x Reihen, Querformat: getauscht). Die Zellen füllen
                    // die Seite exakt aus: Reihenhoehe = verfuegbare Hoehe / Reihen, damit weder
                    // eine Reihe abgeschnitten wird noch Leerraum unten bleibt.
                    BoxWithConstraints(modifier) {
                        val spacing = 4.dp
                        val bottomInset = LocalContentBottomInset.current + 4.dp
                        // Der Pager liegt mit 4.dp horizontalem Padding in diesem Constraints-Block.
                        val gridWidth = maxWidth - 8.dp
                        val availableHeight = maxHeight - bottomInset
                        val (columns, rows) = gridPreset.grid(maxWidth > maxHeight)
                        val cellWidth = einkCellWidth(gridWidth, columns, spacing)
                        val cellHeight = einkCellHeight(availableHeight, rows, spacing)
                        val pages = shown.chunked(rows * columns)
                        val pagerState = rememberPagerState { pages.size.coerceAtLeast(1) }
                        HorizontalPager(
                            state = pagerState,
                            // E-Ink: Seitenwechsel snappen sofort statt Feder-Animation.
                            flingBehavior = pagerFlingBehavior(pagerState, eink),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                            contentPadding = PaddingValues(bottom = bottomInset),
                        ) { pageIndex ->
                            // Preset-Wechsel kann die Seitenzahl schrumpfen, während der Pager noch
                            // die alte pageCount meldet — leere Seite statt Crash auf pages[pageIndex].
                            val page = pages.getOrNull(pageIndex).orEmpty()
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                                verticalArrangement = Arrangement.spacedBy(spacing),
                                userScrollEnabled = false,
                            ) {
                                items(page) { series ->
                                    // Zellgröße direkt an die Kachel reichen: als fillMaxSize in
                                    // einer Wrapper-Box gewinnt sonst das aspectRatio(2/3) der Kachel
                                    // über die Zellhöhe — die Kachel ragt über die Zelle hinaus und
                                    // das Cover wirkt abgeschnitten (#60).
                                    SeriesTile(
                                        series = series,
                                        isLocal = series.remoteId in localSeriesIds,
                                        onClick = { onOpenSeries(series.remoteId, series.sourceId) },
                                        onLongClick = { onDownload(series) },
                                        modifier = Modifier.fillMaxWidth().height(cellHeight).clipToBounds(),
                                    )
                                }
                            }
                        }
                    }
                } else {
                BoxWithConstraints {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridPreset.columns(maxWidth > maxHeight)),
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
                                // Zellenform 2:3 kommt vom Call-Site, nicht aus der Kachel —
                                // sonst überwachst sie die feste Zellhöhe des E-Ink-Rasters.
                                modifier = Modifier.aspectRatio(2f / 3f),
                            )
                        }
                    }
                }
                }
            }
        }
    }
}

