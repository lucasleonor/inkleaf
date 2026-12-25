package com.inkleaf.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.app.ui.slots.resolveSlots
import com.inkleaf.domain.model.Series
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.TileState
import com.inkleaf.ui.slots.UiSlotPack

/**
 * Swap proof: an alternative tile layout — **title above the cover** (own row) instead of a
 * scrim band at the bottom, the same [TileState] surface arranged differently, without touching
 * a single call site. Demonstrates that a UI pack can replace the tile look via the `tiles`
 * region while [SeriesTile] is still called unchanged. ONLY debug/preview, not a user setting.
 *
 * The local/cloud badge is deliberately omitted in this swap proof (not part of the
 * title-on-top layout); production packs should make [TileState.isLocal] visible. Cover loading
 * + the E-Ink filter ([FilteredAsyncImage], `crossfade(false)`) remain host-enforced.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlternativeTile(state: TileState, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val request = remember(state.series.sourceId, state.series.remoteId) {
        ImageRequest.Builder(ctx)
            .data(SourceCover(state.series.sourceId, state.series.remoteId, isSeries = true))
            .crossfade(false).build()
    }
    Column(
        modifier.combinedClickable(onClick = state.onClick, onLongClick = state.onLongClick),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            state.series.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
        FilteredAsyncImage(
            model = request,
            contentDescription = state.series.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(4.dp))
                .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)),
        )
    }
}

/**
 * Shows that the same [SeriesTile] call, via a pack with an alternative `tiles` slot, renders
 * the [AlternativeTile] — same surface, different tile, call site unchanged.
 */
@Preview(widthDp = 200, heightDp = 400)
@Composable
private fun AlternativeTilePreview() {
    val fakeSeries = Series(
        id = 1L,
        sourceId = 0L,
        remoteId = "preview-1",
        title = "Sample series",
    )
    CompositionLocalProvider(
        LocalResolvedSlots provides
            resolveSlots(UiSlotPack(tiles = { state, modifier -> AlternativeTile(state, modifier) })),
    ) {
        SeriesTile(
            series = fakeSeries,
            isLocal = true,
            onClick = {},
            onLongClick = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}
