package com.inkleaf.app.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

import com.inkleaf.domain.model.Series
import com.inkleaf.app.ui.library.eink.EinkPagedGridRenderer
import com.inkleaf.app.ui.library.smartphone.SmartphoneScrollGridRenderer

/**
 * Interface for library grid rendering strategies.
 * Implementations live in the [com.inkleaf.app.ui.library.eink] and [com.inkleaf.app.ui.library.smartphone]
 * subpackages: [EinkPagedGridRenderer] for E-Ink devices and [SmartphoneScrollGridRenderer] for smartphones.
 */
internal interface LibraryGridRenderer {

    /**
     * Renders the library grid.
     *
     * @param series The series to display
     * @param localSeriesIds Set of series IDs that are downloaded locally
     * @param onOpenSeries Callback for when a series is opened: (seriesId, sourceId)
     * @param onLongClick Callback for when a series is long-clicked
     * @param zoom Zoom multiplier for book tile size (E-Ink only, default 1.0f)
     * @param modifier Optional modifier for the grid container
     */
    @Composable
    fun Render(
        series: List<Series>,
        localSeriesIds: Set<String>,
        onOpenSeries: (seriesId: String, sourceId: Long) -> Unit,
        onLongClick: (Series) -> Unit,
        zoom: Float = 1f,
        modifier: Modifier = Modifier,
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
