package com.inkleaf.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import com.inkleaf.ui.slots.TileState
import com.inkleaf.ui.theme.LocalDesignTokens

/**
 * Aurora-Card-Tile (`tiles`-Slot): how [DefaultSeriesTile], but as embossed Card  -  Corner out
 * [LocalDesignTokens] (16dp), Depth over Shadow (`usesShadows`). Becomes only in Smartphone-Mode (LCD)
 * fed, therefore reiner LCD-Card-Look. Content (Cover/Badge/Title) shares they itself with
 * [DefaultSeriesTile] over [TileCoverContent]  -  here distinguishes itself **only the Frame**.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuroraSeriesTile(state: TileState, modifier: Modifier = Modifier) {
    val tokens = LocalDesignTokens.current
    val shape = RoundedCornerShape(tokens.cornerRadius)
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .shadow(if (tokens.usesShadows) tokens.cardElevation + 2.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = state.onClick, onLongClick = state.onLongClick),
    ) {
        TileCoverContent(state)
    }
}
