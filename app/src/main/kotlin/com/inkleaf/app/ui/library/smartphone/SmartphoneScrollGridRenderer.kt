package com.inkleaf.app.ui.library.smartphone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

import com.inkleaf.app.ui.components.SeriesTile
import com.inkleaf.app.ui.components.LocalContentBottomInset
import com.inkleaf.app.ui.library.LibraryGridRenderer
import com.inkleaf.domain.model.Series

/**
 * Smartphone/standard device grid renderer: scrolling grid without pagination.
 * Uses a fixed column count and traditional scrolling behavior.
 * This is a singleton object.
 */
internal object SmartphoneScrollGridRenderer : LibraryGridRenderer {

    @Composable
    override fun Render(
        series: List<Series>,
        localSeriesIds: Set<String>,
        onOpenSeries: (seriesId: String, sourceId: Long) -> Unit,
        onLongClick: (Series) -> Unit,
        zoom: Float,
        modifier: Modifier,
    ) {
        val gridColumns = 3 // Only used by smartphone grid
        // zoom is E-Ink only; the scroll grid keeps its fixed column count
        LazyVerticalGrid(
            columns = GridCells.Fixed(gridColumns),
            // No padding at top — covers connect directly to the TopBar. Space at bottom is
            // reserved for the overlaying menu bar so the last row stays free;
            // the grid fills to the bottom edge and appears behind the bar.
            modifier = modifier.padding(horizontal = 4.dp),
            contentPadding = PaddingValues(bottom = LocalContentBottomInset.current + 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(series) { seriesItem ->
                SeriesTile(
                    series = seriesItem,
                    isLocal = seriesItem.remoteId in localSeriesIds,
                    onClick = { onOpenSeries(seriesItem.remoteId, seriesItem.sourceId) },
                    onLongClick = { onLongClick(seriesItem) },
                )
            }
        }
    }
}
