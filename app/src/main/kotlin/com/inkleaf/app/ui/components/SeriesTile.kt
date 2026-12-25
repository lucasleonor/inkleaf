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
 * Library-Tile for a Series: Cover (sources-agnostic over [SourceCover]/Coil-Fetcher),
 * Local/Cloud-Badge top right, Title-Band bottom. **Addressable Chrome-Building**  -  the Call
 * runs over the `tiles`-Region the UI-Slot-Seam ([LocalResolvedSlots]), so a UI-Pack exact
 * this Tile replace can instead every Grid-Caller (Target modular UI, `big-picture-and-goals.md`).
 * The Signature remains unchanged; both Call-Sites (Library, Groups) are untouched.
 */
@Composable
fun SeriesTile(
    series: Series,
    isLocal: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LocalResolvedSlots.current.tiles(TileState(series, isLocal, onClick, onLongClick), modifier)
}

/**
 * The bundled Onyx-Renderer the Tile (Default the `tiles`-Slots), verbatim out the previous
 * [SeriesTile] extracted. Cover-dominates → the Frame remains cross-device a Border (consumes
 * the Picture a); Color carries the Accent in remaining Chrome, not the Tile.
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
 * The **invariant shared** Content every Series-Tile: Cover (sources-agnostic over [SourceCover],
 * E-Ink-Filter over [FilteredAsyncImage]), Local/Cloud-Badge top right, [TileTitleBand] bottom. Only the
 * **Frame** (Border vs. Card-Shadow) distinguishes [DefaultSeriesTile] and [AuroraSeriesTile]  -  the
 * Content lives in one place (`shared-structure-before-variants`). Fills its Box-Slot (`fillMaxSize`).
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

        // Local/Cloud-Badge with opaque Background (on each Cover visible).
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

        TileTitleBand(state.series.title, Modifier.align(Alignment.BottomStart))
    }
}

/** Scrim behind the Title  -  dark enough, that whiter Text on each Cover readable remains. */
private val TileScrim = Color.Black.copy(alpha = 0.7f)

/**
 * Shared Title at the lower Edge of a Cover-Tile (Series **and** Group): darker Scrim,
 * whiter Text, one place for the Look  -  no 2× hard `Color.Black`/`10.sp` over the Grids
 * scattered (Consistency + a future UI-Pack swaps exact here).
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
