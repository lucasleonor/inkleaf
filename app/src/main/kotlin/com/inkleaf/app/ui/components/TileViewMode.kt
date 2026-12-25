package com.inkleaf.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens

/**
 * Three Display for the Collections-/Libraries-Listen  -  shared (DRY), so both Tabs
 * same Mechanism use. [columns] = `null` for the Line, otherwise the Number the
 * Cover-Grid (Tile = denser 4it-Grid, big Tile = 3it-Grid).
 */
enum class TileViewMode(val columns: Int?) {
    LIST(null),
    TILE(4),
    LARGE_TILE(3),
}

/** Safe Parse the persisted Strings; unknown falls on [fallback]. */
fun tileViewModeOf(value: String?, fallback: TileViewMode): TileViewMode =
    runCatching { value?.let { TileViewMode.valueOf(it) } }.getOrNull() ?: fallback

/** Next Mode in Rotations-Cycle List → Tile → big Tile → List. */
fun TileViewMode.next(): TileViewMode = when (this) {
    TileViewMode.LIST -> TileViewMode.TILE
    TileViewMode.TILE -> TileViewMode.LARGE_TILE
    TileViewMode.LARGE_TILE -> TileViewMode.LIST
}

/**
 * **A** Toggle-Button (how the Listen/Gitter-Toggle in the Book-Details), the the three Views
 * rotated: shows the Icon the **current** Mode, a Tip switches on the next. For the
 * Top-Bar (compact, neutral Chrome  -  no Duration-Accent).
 */
@Composable
fun RotatingViewModeButton(
    current: TileViewMode,
    onSelect: (TileViewMode) -> Unit,
    listLabel: String,
    tileLabel: String,
    largeTileLabel: String,
) {
    val (icon, label) = when (current) {
        TileViewMode.LIST -> AppIcons.ListView to listLabel
        TileViewMode.TILE -> AppIcons.GridView to tileLabel
        TileViewMode.LARGE_TILE -> AppIcons.LargeGridView to largeTileLabel
    }
    IconButton(onClick = { onSelect(current.next()) }) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Cover-dominated Tile with 2×2-Collage the first four Members-Cover, Hairline-Frame and
 * Title bottom ([TileTitleBand])  -  **the shared Tile-Mechanism** for Libraries **and**
 * Collections (DRY, in one place). Optional Overlays [topStart] (e.g. Type-Chip) and [topEnd]
 * (e.g. Actions) lie in the upper Corners.
 */
@Composable
fun CollageTile(
    covers: List<SourceCover>,
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    topStart: (@Composable () -> Unit)? = null,
    topEnd: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        CompositeCover(covers)
        topStart?.let { Box(Modifier.align(Alignment.TopStart).padding(4.dp)) { it() } }
        topEnd?.let { Box(Modifier.align(Alignment.TopEnd)) { it() } }
        TileTitleBand(name, Modifier.align(Alignment.BottomStart))
    }
}

/**
 * 2×2-Collage the first four Cover. Missing Slots stay calm Areas  -  at 1-3 Members
 * becomes stets the Quartet-Grid shown. Shared between Library- and Collection-Tiles.
 */
@Composable
fun CompositeCover(covers: List<SourceCover>) {
    Column(Modifier.fillMaxSize()) {
        repeat(2) { row ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                repeat(2) { col ->
                    CoverSlot(
                        cover = covers.getOrNull(row * 2 + col),
                        modifier = Modifier.fillMaxSize().weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * Shared **Listen-Row** (DRY out the Collections): Hairline-Frame, Title + optional
 * Subtitle links, optional [trailing]-Slot right (Badge/Actions). For the Listen-View
 * from Libraries **and** Collections.
 */
@Composable
fun EntityListRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(EinkTokens.tileRadius))
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke(this)
    }
}

@Composable
private fun CoverSlot(cover: SourceCover?, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (cover != null) {
            val request = remember(cover) {
                ImageRequest.Builder(ctx).data(cover).crossfade(false).build()
            }
            FilteredAsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
