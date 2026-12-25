package com.inkleaf.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.inkleaf.app.ui.slots.resolveSlots
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.ReaderChromeSlot
import com.inkleaf.ui.slots.ReaderOverlayState
import com.inkleaf.ui.slots.ReaderScaffoldState
import com.inkleaf.ui.slots.UiSlotPack

/**
 * Swap proof: a **minimal** alternative reader scaffold — only content + the chrome menu bar via
 * the `overlay` region, without status footer, tap-zone hints and start hint — the same
 * [ReaderScaffoldState] surface arranged differently (more compactly), without touching the
 * [ReaderScaffold] (the host wrapper) or the readers. Demonstrates that a UI pack can rearrange
 * the whole reading chrome via the `readerChrome` region (and omit pieces), while the scaffold
 * call in the five readers stays unchanged. ONLY debug/preview, not a user setting.
 *
 * Deliberately **omitted** in this swap proof: [ReaderScaffoldState.footer] (the `ReaderStatusBar`
 * aligns itself `BottomCenter` — a pack that wants it placed differently supplies its own footer),
 * the tap-zone hints and the start hint; production packs should place these.
 * Tap-zone navigation ([ReaderScaffoldState.onPrev]/[onNext]/[onToggleChrome] or
 * [ReaderScaffoldState.tapZones]) and the E-Ink scrim of the menu bar remain enforced via the
 * `overlay` region or the host; refresh/engine navigation (seam B) are not part of the surface at all.
 */
@Composable
fun AlternativeReaderChrome(state: ReaderScaffoldState) {
    Box(Modifier.fillMaxSize().background(state.background)) {
        state.content()

        // Chrome menu bar via the overlay region (BoxScope extension → explicit receiver).
        if (state.chromeVisible) {
            val overlay = LocalResolvedSlots.current.overlay
            with(this) {
                overlay(
                    ReaderOverlayState(
                        title = state.title,
                        onBack = state.onBack,
                        onHome = state.onHome,
                        onSettings = state.onSettings,
                        actions = state.actions,
                    ),
                )
            }
        }
    }
}

/**
 * Shows that the same scaffold path, via a pack with an alternative `readerChrome` slot, renders
 * the [AlternativeReaderChrome] — same surface, different scaffold, call site unchanged.
 */
@Preview(widthDp = 360, heightDp = 480)
@Composable
private fun AlternativeReaderChromePreview() {
    val alternative: ReaderChromeSlot = { state -> AlternativeReaderChrome(state) }
    val state = ReaderScaffoldState(
        chromeVisible = true,
        onToggleChrome = {},
        title = "Sample title",
        onBack = {},
        onHome = {},
        onSettings = {},
        onPrev = {},
        onNext = {},
        content = {
            Box(Modifier.fillMaxSize().background(Color.DarkGray), contentAlignment = Alignment.Center) {
                Text("Page content", color = Color.White)
            }
        },
    )
    CompositionLocalProvider(
        LocalResolvedSlots provides resolveSlots(UiSlotPack(readerChrome = alternative)),
    ) {
        LocalResolvedSlots.current.readerChrome(state)
    }
}
