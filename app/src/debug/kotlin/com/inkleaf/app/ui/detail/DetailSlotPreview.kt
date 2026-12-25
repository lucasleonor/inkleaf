package com.inkleaf.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.inkleaf.app.ui.slots.resolveSlots
import com.inkleaf.ui.slots.DetailScaffoldState
import com.inkleaf.ui.slots.DetailSlot
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.UiSlotPack

/**
 * Swap proof: an alternative detail scaffold — **own slim title bar** (a simple
 * [Column] with title [Text]) instead of the `header` slot and **without** a Material Scaffold —
 * the same [DetailScaffoldState] surface framed differently, without touching the call sites
 * (SeriesDetail/GroupBrowse). Demonstrates that a UI pack can replace the whole detail scaffold
 * via the `detail` region. ONLY debug/preview, not a user setting.
 *
 * Deliberately omitted surface capabilities (R1–R4 lesson): the
 * [DetailScaffoldState.snackbarHost] is not rendered (own framing without a snackbar anchor) and
 * the [DetailScaffoldState.actions] are omitted (the slim title bar has no action column).
 * Production packs should place both. The body is called with zero padding because this
 * framing produces no Material insets padding.
 */
@Composable
fun AlternativeDetailScaffold(state: DetailScaffoldState) {
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Text(
            text = state.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
        state.content(PaddingValues(0.dp))
    }
}

/**
 * Shows that the same `detail` call, via a pack with an alternative `detail` slot, renders the
 * [AlternativeDetailScaffold] — same [DetailScaffoldState] surface, different framing,
 * call site unchanged.
 */
@Preview(widthDp = 360, heightDp = 240)
@Composable
private fun AlternativeDetailPreview() {
    val alternative: DetailSlot = { state -> AlternativeDetailScaffold(state) }
    val state = DetailScaffoldState(
        title = "Sample series",
        onBack = {},
        actions = {},
        content = { padding ->
            Box(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                Text("Body content (host-built)")
            }
        },
    )
    CompositionLocalProvider(
        LocalResolvedSlots provides resolveSlots(UiSlotPack(detail = alternative)),
    ) {
        LocalResolvedSlots.current.detail(state)
    }
}
