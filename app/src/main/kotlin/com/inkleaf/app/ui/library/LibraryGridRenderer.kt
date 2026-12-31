package com.inkleaf.app.ui.library

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.inkleaf.app.ui.components.LocalContentBottomInset
import com.inkleaf.app.ui.components.SeriesTile
import com.inkleaf.app.ui.library.LibraryGridCalculator.Companion.SPACING
import com.inkleaf.app.ui.library.eink.EinkPagedGridRenderer
import com.inkleaf.app.ui.library.smartphone.SmartphoneScrollGridRenderer
import com.inkleaf.domain.model.Series

/**
 * Base class for library grid rendering strategies. Owns the shared layout calculation
 * ([LibraryGridCalculator]) and page drawing ([DrawPage]); subclasses only decide how pages
 * are presented.
 * Implementations live in the [com.inkleaf.app.ui.library.eink] and [com.inkleaf.app.ui.library.smartphone]
 * subpackages: [EinkPagedGridRenderer] for E-Ink devices and [SmartphoneScrollGridRenderer] for smartphones.
 */
internal abstract class LibraryGridRenderer {
    abstract val scrollEnabled: Boolean

    /**
     * Renders the library grid.
     *
     * @param series The series to display
     * @param localSeriesIds Set of series IDs that are downloaded locally
     * @param librarySeriesKeys (sourceId, remoteId) pairs in the curated library → library badge
     * @param onOpenSeries Callback for when a series is opened: (seriesId, sourceId)
     * @param onLongClick Callback for when a series is long-clicked
     * @param zoom Zoom multiplier for book tile size (default 1.0f)
     * @param modifier Optional modifier for the grid container
     */
    @Composable
    fun Render(
        series: List<Series>,
        localSeriesIds: Set<String>,
        onOpenSeries: (seriesId: String, sourceId: Long) -> Unit,
        onLongClick: (Series) -> Unit,
        zoom: Float = 1f,
        librarySeriesKeys: Set<Pair<Long, String>> = emptySet(),
        modifier: Modifier = Modifier,
    ) {
        BoxWithConstraints(modifier) {
            val bottomInset = LocalContentBottomInset.current + SPACING
            val layout = LibraryGridCalculator(zoom = zoom).calculate(
                maxWidth = maxWidth,
                maxHeight = maxHeight,
                bottomInset = bottomInset,
            )
            Render(series, layout, bottomInset, localSeriesIds, librarySeriesKeys, onOpenSeries, onLongClick)
        }
    }

    @Composable
    protected fun DrawPage(
        items: List<Series>,
        localSeriesIds: Set<String>,
        librarySeriesKeys: Set<Pair<Long, String>>,
        onOpenSeries: (String, Long) -> Unit,
        onLongClick: (Series) -> Unit,
        itemWidth: Dp
    ) {
        LazyVerticalGrid(
            columns = FixedSizeMinGap(itemWidth, SPACING),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = ArrangementEvenlyMinGap(),
            verticalArrangement = ArrangementEvenlyMinGap(),
            userScrollEnabled = scrollEnabled,
        ) {
            items(items) { seriesItem ->
                SeriesTile(
                    series = seriesItem,
                    isLocal = seriesItem.remoteId in localSeriesIds,
                    inLibrary = (seriesItem.sourceId to seriesItem.remoteId) in librarySeriesKeys,
                    onClick = { onOpenSeries(seriesItem.remoteId, seriesItem.sourceId) },
                    onLongClick = { onLongClick(seriesItem) },
                )
            }
        }
    }

    @Composable
    protected abstract fun Render(
        series: List<Series>,
        layout: LibraryGridLayout,
        bottomInset: Dp,
        localSeriesIds: Set<String>,
        librarySeriesKeys: Set<Pair<Long, String>>,
        onOpenSeries: (String, Long) -> Unit,
        onLongClick: (Series) -> Unit
    )
}

/**
 * Selector function for the appropriate grid renderer based on device type.
 * Returns singleton objects for each device type.
 *
 * @param eink Whether the device is an E-Ink device (true) or smartphone (false)
 * @return The appropriate [LibraryGridRenderer] singleton object
 */
internal fun libraryGridRenderer(eink: Boolean): LibraryGridRenderer =
    if (eink) {
        EinkPagedGridRenderer
    } else {
        SmartphoneScrollGridRenderer
    }

