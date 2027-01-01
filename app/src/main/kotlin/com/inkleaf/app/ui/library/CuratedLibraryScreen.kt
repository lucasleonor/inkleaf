package com.inkleaf.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.domain.model.Series
import com.inkleaf.ui.icons.AppIcons

/**
 * Curated library home tab: only series the user explicitly added, sorted per the
 * persisted [com.inkleaf.domain.model.LibrarySortOrder] (default: last read first).
 *
 * Reuses the shared library grid ([libraryGridRenderer]) and the `tiles`-slot
 * [com.inkleaf.app.ui.components.SeriesTile]. Entries whose source is gone resolve to
 * a fallback [Series] carrying the cached title (StubSource pattern) — the cover shows
 * the placeholder, the title band still renders.
 */
@Composable
fun CuratedLibraryScreen(
    onOpenSeries: (seriesId: String, sourceId: Long) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    viewModel: CuratedLibraryViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val items by viewModel.items.collectAsState()
    val gridZoom by viewModel.gridZoom.collectAsState()
    val eink = LocalEinkMode.current

    if (items.isEmpty()) {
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
                Text(s.curatedLibraryEmpty, textAlign = TextAlign.Center)
            }
        }
    } else {
        libraryGridRenderer(eink).Render(
            series = items.map { it.series ?: it.toFallbackSeries() },
            localSeriesIds = emptySet(),
            onOpenSeries = onOpenSeries,
            onLongClick = {},
            zoom = gridZoom,
            modifier = modifier.fillMaxSize(),
        )
    }
}

/** Placeholder series for an unavailable entry: cached identity + title, no cover/metadata. */
private fun CuratedLibraryItem.toFallbackSeries() = Series(
    id = 0,
    sourceId = sourceId,
    remoteId = seriesRemoteId,
    title = title,
)
