package com.inkleaf.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.domain.model.Series
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.TileState

/**
 * Library tile for a series: cover (source-agnostic via [SourceCover]/Coil fetcher),
 * local/cloud badge top-right, title band at the bottom. **Addressable chrome component** — the call
 * goes through the `tiles` region of the UI-slot seam ([LocalResolvedSlots]), so a UI pack can replace
 * exactly this tile instead of every grid caller (goal: modular UI, `big-picture-and-goals.md`).
 * The signature stays unchanged; both call sites (library, groups) are untouched.
 */
@Composable
fun SeriesTile(
    series: Series,
    isLocal: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    inLibrary: Boolean = false,
    modifier: Modifier = Modifier,
) {
    LocalResolvedSlots.current.tiles(TileState(series, isLocal, inLibrary, onClick, onLongClick), modifier)
}

/**
 * The built-in Onyx renderer of the tile (default of the `tiles` slot), extracted verbatim from the previous
 * [SeriesTile]. Cover-dominated → the frame stays a border across devices (it frames
 * the image); color is carried by the accent in the rest of the chrome, not by the tile.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DefaultSeriesTile(state: TileState, modifier: Modifier = Modifier) {
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(4.dp))
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
            .combinedClickable(onClick = state.onClick, onLongClick = state.onLongClick),
    ) {
        TileCoverContent(state)
    }
}

/**
 * The **invariant shared** content of every series tile: cover (source-agnostic via [SourceCover],
 * E-Ink filter via [FilteredAsyncImage]), local/cloud badge top-right, [TileTitleBand] at the bottom. Only the
 * **frame** (border vs. card shadow) distinguishes [DefaultSeriesTile] and [AuroraSeriesTile] — the
 * content lives in ONE place (`shared-structure-before-variants`). Fills its Box slot (`fillMaxSize`).
 */
@Composable
internal fun TileCoverContent(state: TileState) {
    val ctx = LocalContext.current
    val request = remember(state.series.sourceId, state.series.remoteId) {
        ImageRequest.Builder(ctx)
            .data(SourceCover(state.series.sourceId, state.series.remoteId, isSeries = true))
            .crossfade(false).build()
    }
    Box(Modifier.fillMaxSize()) {
        FilteredAsyncImage(
            model = request,
            contentDescription = state.series.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Local/cloud badge with opaque background (visible on every cover).
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(24.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), CircleShape)
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (state.isLocal) AppIcons.Local else AppIcons.Cloud,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }

        // Library badge top-left (Browse tab: series is in the curated library).
        if (state.inLibrary) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(24.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), CircleShape)
                    .padding(3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    AppIcons.Library,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        TileTitleBand(state.series.title, Modifier.align(Alignment.BottomStart))
    }
}

/** Scrim behind the title band — dark enough that white text stays readable on every cover. */
private val TileScrim = Color.Black.copy(alpha = 0.7f)

/**
 * Shared title band at the bottom edge of a cover tile (series **and** group): dark scrim,
 * white text, one place for the look — no 2× hardcoded `Color.Black`/`10.sp` scattered across the
 * grids (consistency + a future UI pack swaps exactly here).
 */
@Composable
fun TileTitleBand(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        modifier = modifier
            .fillMaxWidth()
            .background(TileScrim)
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}
