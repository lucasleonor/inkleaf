package com.inkleaf.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.inkleaf.app.ui.slots.resolveSlots
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.OverlaySlot
import com.inkleaf.ui.slots.ReaderOverlayState
import com.inkleaf.ui.slots.UiSlotPack

/**
 * Swap proof: an alternative reader chrome menu bar — **shortcuts (Home/Settings) on the left**,
 * **title centered**, back on the right — the same [ReaderOverlayState] surface arranged
 * differently, without touching the [ReaderScaffold]. Demonstrates that a UI pack can replace
 * the bar via the `overlay` region while the scaffold call stays unchanged. ONLY debug/preview,
 * not a user setting.
 *
 * The reader-specific [ReaderOverlayState.actions] are deliberately omitted in this swap proof
 * (the centered title layout has no action column); production packs should place them. The
 * E-Ink scrim ([readerOverlayScrim]) + the visibility (chromeVisible) remain host-enforced.
 */
@Composable
fun BoxScope.AlternativeReaderOverlay(state: ReaderOverlayState) {
    Row(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(readerOverlayScrim(Color.Black, 0.45f))
            .displayCutoutPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = state.onHome) {
            Icon(AppIcons.Home, contentDescription = null, tint = Color.White)
        }
        IconButton(onClick = state.onSettings) {
            Icon(AppIcons.Settings, contentDescription = null, tint = Color.White)
        }
        Text(
            text = state.title,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        IconButton(onClick = state.onBack) {
            Icon(AppIcons.Back, contentDescription = null, tint = Color.White)
        }
    }
}

/**
 * Shows that the same scaffold call, via a pack with an alternative `overlay` slot, renders the
 * [AlternativeReaderOverlay] — same surface, different bar, call site unchanged.
 */
@Preview(widthDp = 360, heightDp = 120)
@Composable
private fun AlternativeOverlayPreview() {
    val alternative: OverlaySlot = { state -> AlternativeReaderOverlay(state) }
    val state = ReaderOverlayState(
        title = "Sample title",
        onBack = {},
        onHome = {},
        onSettings = {},
        actions = {},
    )
    CompositionLocalProvider(
        LocalResolvedSlots provides resolveSlots(UiSlotPack(overlay = alternative)),
    ) {
        Box(Modifier.fillMaxSize().background(Color.DarkGray)) {
            // overlay is a BoxScope extension; the BoxScope receiver (this Box) is made explicit
            // via `with(this)` (the implicit receiver does not apply to function values).
            val overlay = LocalResolvedSlots.current.overlay
            with(this) { overlay(state) }
        }
    }
}
