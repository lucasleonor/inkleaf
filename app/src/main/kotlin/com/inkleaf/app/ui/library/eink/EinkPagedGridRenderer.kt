package com.inkleaf.app.ui.library.eink

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

import com.inkleaf.app.ui.components.pagerFlingBehavior
import com.inkleaf.app.ui.library.LibraryGridLayout
import com.inkleaf.app.ui.library.LibraryGridRenderer
import com.inkleaf.domain.model.Series

/**
 * E-Ink device grid renderer: paged grid with calculated cell sizes.
 * Uses HorizontalPager to provide swipeable pages instead of animated scrolling.
 * This is a singleton object, not a class with constructor parameters.
 */
internal object EinkPagedGridRenderer : LibraryGridRenderer() {
    override val scrollEnabled: Boolean = false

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
        val pages = series.chunked(layout.rows * layout.columns)

        val pagerState = rememberPagerState { pages.size.coerceAtLeast(1) }
        HorizontalPager(
            state = pagerState,
            // E-Ink: page changes snap instantly instead of a spring animation.
            flingBehavior = pagerFlingBehavior(pagerState, eink = true),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomInset),
        ) { pageIndex ->
            val page = pages.getOrElse(pageIndex) { emptyList() }
            DrawPage(page, localSeriesIds, librarySeriesKeys, onOpenSeries, onLongClick, layout.cellWidth)
        }
    }
}
