package com.inkleaf.ui.slots

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Capability surface of the **whole reader chrome**: the host-built pieces that a
 * [ReaderChromeSlot] pack arranges into the reading UI —
 * full-screen background ([background]), tap zones (declarative via [tapZones]: the geometry belongs
 * to the host, the screen supplies only the action per zone; `null` = the screen handles taps itself),
 * tap zone hints ([showTapZoneHints]), the chrome
 * menu bar (via the `overlay` region from [title]/[onBack]/[onHome]/[onSettings]/[actions]),
 * the optional status footer ([footer]), the persistent info bars ([persistentBars]), the
 * start hint and the actual [content].
 *
 * **Does NOT carry the `Viewer` (seam B).** `ReaderScaffold` uses the viewer only to derive
 * [chromeVisible] (from `chrome.chromeVisible`) and [onToggleChrome] (`chrome::toggleChrome`) —
 * `refreshScheduler`/`navigateTo`/`onPageSettled` are never touched by the scaffold. So
 * seam B (refresh scheduler, engine navigation) stays fully outside the swappable surface; a
 * chrome pack cannot touch it. The E-Ink scrim and the animation-gating paths also remain
 * host-/core-enforced, not part of this.
 */
/**
 * Optional bottom-sheet capability of the reader chrome. The HOST owns the open mechanics
 * (upward bottom-edge swipe, an expandable peek bar shown while chrome is visible, scrim,
 * expand/collapse) and ENFORCES the E-Ink invariants (no motion on E-Ink); the reader supplies
 * only [content] (arbitrary — e.g. a tabbed panel). `null` on [ReaderScaffoldState] = no bottom
 * sheet for this reader (default; Paged/Comic/Webtoon/Epub).
 */
data class ReaderBottomSheet(
    val expanded: Boolean,
    val onExpandedChange: (Boolean) -> Unit,
    /** Label of the collapsed peek bar (only shown while the chrome is visible). */
    val peekLabel: String,
    /** Reader-provided body (the tabs live here — the host does not know about them). */
    val content: @Composable () -> Unit,
)

data class ReaderScaffoldState(
    val chromeVisible: Boolean,
    val onToggleChrome: () -> Unit,
    val title: String,
    val onBack: () -> Unit,
    val onHome: () -> Unit,
    val onSettings: () -> Unit,
    val onPrev: () -> Unit,
    val onNext: () -> Unit,
    val background: Color = Color.Black,
    val actions: @Composable RowScope.() -> Unit = {},
    /**
     * Declarative tap zones (host-owned geometry, action per zone as data). `null` = the screen
     * handles taps itself (escape hatch for comic: panel hit-test/zoom in the content lambda) →
     * no host tap layer. Replaces the former opaque `tapModifier`.
     */
    val tapZones: ReaderTapZones? = null,
    val footer: (@Composable BoxScope.() -> Unit)? = null,
    val persistentBars: (@Composable BoxScope.() -> Unit)? = null,
    /**
     * Whether the tap-zone hints (prev/next page chips) appear when the chrome is visible. The
     * standard thirds readers (paged/epub/novel) want them (`true`); readers with bespoke gestures
     * (comic/webtoon) set `false` — their hints do not fit their own gesture logic.
     */
    val showTapZoneHints: Boolean = true,
    /**
     * Optional bottom sheet (content reader-provided, mechanics host-owned). `null` = none.
     * Host-enforced E-Ink invariants: instant on E-Ink, animated only on phone.
     */
    val bottomSheet: ReaderBottomSheet? = null,
    /**
     * When true, the host excludes the left/right screen edges of the reader from the system BACK
     * gesture (`Modifier.systemGestureExclusion`, OS-capped at 200dp/edge) so edge swipes go to the
     * reader instead of triggering predictive-back. Used by the Novel reader, whose reading gestures
     * collide with the system swipe-back. NOTE: the system HOME swipe-up cannot be disabled by any
     * app (OS guarantee) — this only holds off the back-edge swipes.
     */
    val gestureExclusion: Boolean = false,
    val content: @Composable () -> Unit,
)
