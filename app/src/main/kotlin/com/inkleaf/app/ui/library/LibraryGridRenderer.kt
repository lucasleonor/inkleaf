package com.inkleaf.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

import com.inkleaf.app.ui.components.SeriesTile
import com.inkleaf.app.ui.components.pagerFlingBehavior
import com.inkleaf.app.ui.components.LocalContentBottomInset
import com.inkleaf.domain.model.Series

/**
 * Sealed interface for library grid rendering strategies.
 * E-Ink devices use a paged grid via HorizontalPager, while smartphones use a scrolling grid.
 */
internal sealed interface LibraryGridRenderer {

    /**
     * Renders the library grid.
     *
     * @param series The series to display
     * @param localSeriesIds Set of series IDs that are downloaded locally
     * @param onOpenSeries Callback for when a series is opened: (seriesId, sourceId)
     * @param onLongClick Callback for when a series is long-clicked
     * @param modifier Optional modifier for the grid container
     */
    @Composable
    fun Render(
        series: List<Series>,
        localSeriesIds: Set<String>,
        onOpenSeries: (seriesId: String, sourceId: Long) -> Unit,
        onLongClick: (Series) -> Unit,
        modifier: Modifier = Modifier,
    )
}

/**
 * E-Ink device grid renderer: paged grid with calculated cell sizes.
 * Uses HorizontalPager to provide swipeable pages instead of animated scrolling.
 *
 * @param eink Whether to use E-Ink specific fling behavior (always true for this renderer)
 */
internal class EinkPagedGridRenderer(
    private val eink: Boolean = true,
) : LibraryGridRenderer {

    @Composable
    override fun Render(
        series: List<Series>,
        localSeriesIds: Set<String>,
        onOpenSeries: (seriesId: String, sourceId: Long) -> Unit,
        onLongClick: (Series) -> Unit,
        modifier: Modifier,
    ) {
        BoxWithConstraints(modifier) {
            val spacing = 4.dp
            val bottomInset = LocalContentBottomInset.current + 4.dp
            val layout = LibraryGridCalculator().calculate(
                maxWidth = maxWidth,
                maxHeight = maxHeight,
                bottomInset = bottomInset,
            )
            val pages = series.chunked(layout.rows * layout.columns)

            val pagerState = rememberPagerState { pages.size.coerceAtLeast(1) }
            HorizontalPager(
                state = pagerState,
                // E-Ink: page changes snap instantly instead of a spring animation.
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
                    items(pages[pageIndex]) { seriesItem ->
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
    }
}

/**
 * Smartphone/standard device grid renderer: scrolling grid without pagination.
 * Uses a fixed column count and traditional scrolling behavior.
 */
internal class SmartphoneScrollGridRenderer : LibraryGridRenderer {

    @Composable
    override fun Render(
        series: List<Series>,
        localSeriesIds: Set<String>,
        onOpenSeries: (seriesId: String, sourceId: Long) -> Unit,
        onLongClick: (Series) -> Unit,
        modifier: Modifier,
    ) {
        val gridColumns = 3 // Only used by smartphone grid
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

/**
 * FixedSizeMinGap is a [GridCells] implementation that guarantees GridCells.FixedSize behavior while maintaining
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

/**
 * Selector function for the appropriate grid renderer based on device type.
 *
 * @param eink Whether the device is an E-Ink device (true) or smartphone (false)
 * @return The appropriate [LibraryGridRenderer] implementation
 */
internal fun libraryGridRenderer(eink: Boolean): LibraryGridRenderer =
    if (eink) {
        EinkPagedGridRenderer(eink = true)
    } else {
        SmartphoneScrollGridRenderer()
    }
