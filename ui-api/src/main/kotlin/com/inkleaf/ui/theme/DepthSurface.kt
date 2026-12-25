package com.inkleaf.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

/**
 * Depth, device-class-appropriate: on **LCD** via shadows (elevation), on **E-Ink** (mono **and**
 * Kaleido) via a hairline border — because shadows ghost on E-Ink. The decision lives in
 * the [DesignTokens] (`usesShadows`), not in the caller; so no component needs to know an `isEink`.
 *
 * A composable modifier (reads [LocalDesignTokens]), usable on any card/tile/surface area:
 * `Modifier.depthSurface(shape)`. Replaces the scattered `clip + background + border` pattern and
 * makes the same component correct across all three platforms.
 */
@Composable
fun Modifier.depthSurface(
    shape: Shape,
    background: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
): Modifier {
    val tokens = LocalDesignTokens.current
    return if (tokens.usesShadows) {
        this
            .shadow(tokens.cardElevation, shape)
            .clip(shape)
            .background(background)
    } else {
        this
            .clip(shape)
            .background(background)
            .border(EinkTokens.hairline, borderColor, shape)
    }
}
