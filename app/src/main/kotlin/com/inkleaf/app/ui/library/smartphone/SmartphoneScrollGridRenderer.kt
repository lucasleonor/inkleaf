package com.inkleaf.app.ui.library.smartphone

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.inkleaf.app.ui.library.LibraryGridLayout
import com.inkleaf.app.ui.library.LibraryGridRenderer
import com.inkleaf.domain.model.Series

/**
 * Smartphone/standard device grid renderer: scrolling grid without pagination.
 * Uses a fixed column count and traditional scrolling behavior.
 * This is a singleton object.
 */
internal object SmartphoneScrollGridRenderer : LibraryGridRenderer() {
    override val scrollEnabled: Boolean = true

    @Composable
    override fun Render(
        series: List<Series>,
        layout: LibraryGridLayout,
        bottomInset: Dp,
        localSeriesIds: Set<String>,
        librarySeriesKeys: Set<Pair<Long, String>>,
        onOpenSeries: (String, Long) -> Unit,
        onLongClick: (Series) -> Unit
    ) {
        DrawPage(series, localSeriesIds, librarySeriesKeys, onOpenSeries, onLongClick, layout.cellWidth)
    }
}
