package com.inkleaf.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.ReaderBottomSheet
import com.inkleaf.ui.slots.ReaderOverlayState
import com.inkleaf.ui.slots.ReaderScaffoldState
import com.inkleaf.ui.slots.ReaderTapZones
import com.inkleaf.ui.slots.dispatch
import kotlinx.coroutines.delay

/** Display the Start-Hint top centered, before it again disappears. */
private const val START_HINT_MILLIS = 1500L

/**
 * Shared Reader-Scaffold: encapsulates the over all Reader identical Chrome-Mechanism  - 
 * the black Fullscreen-Background, the Third-Tap-Zones (links → [onPrev],
 * right → [onNext], Center → `chrome.toggleChrome()`), the Chrome-Menu (behind the
 * `overlay`-Slot-Region, default [DefaultReaderOverlay]), the Tap-Zones-Hints, a optional
 * Status-Footer ([footer]) and the Start-Hint.
 *
 * It belongs in exactly one place per `shared-structure-before-variants`: all
 * readers build on it instead of a parallel line. The Tap-Zones are **declarative** ([tapZones]):
 * the Third-Geometry belongs the Host, the Reader provides per Zone only the Action (Webtoon:
 * E-Ink-gated Frame-Jumps). Reader with real Custom-Gesten (Comic: Panel-Hit-Test/Zoom with
 * Viewport-Geometry) pass `tapZones = null` and treat Taps in the content-Lambda itself.
 *
 * Thinner **Host-Wrapper** the `readerChrome`-Slot-Region (C1): forms out the [chrome]-[Viewer]
 * (Seam B) the derived `chromeVisible`/`onToggleChrome`, builds the [ReaderScaffoldState]-Surface
 * and calls the resolved Slot (Default = [DefaultReaderScaffold]). The Signature remains unchanged,
 * so the five Reader-Call-Sites untouched stay.
 */
@Composable
fun ReaderScaffold(
    chrome: Viewer,
    title: String,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Color.Black,
    actions: @Composable RowScope.() -> Unit = {},
    tapZones: ReaderTapZones? = ReaderTapZones.HorizontalThirds(onPrev, chrome::toggleChrome, onNext),
    footer: (@Composable BoxScope.() -> Unit)? = null,
    persistentBars: (@Composable BoxScope.() -> Unit)? = null,
    showTapZoneHints: Boolean = true,
    bottomSheet: ReaderBottomSheet? = null,
    gestureExclusion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val chromeVisible by chrome.chromeVisible.collectAsState()
    val state = ReaderScaffoldState(
        chromeVisible = chromeVisible,
        onToggleChrome = chrome::toggleChrome,
        title = title,
        onBack = onBack,
        onHome = onHome,
        onSettings = onSettings,
        onPrev = onPrev,
        onNext = onNext,
        background = background,
        actions = actions,
        tapZones = tapZones,
        footer = footer,
        persistentBars = persistentBars,
        showTapZoneHints = showTapZoneHints,
        bottomSheet = bottomSheet,
        gestureExclusion = gestureExclusion,
        content = content,
    )
    // `modifier` is host layout  -  as a Box wrapper for the slot, not in the Surface; the Renderer
    // does the `fillMaxSize().background(...)` itself.
    Box(modifier) { LocalResolvedSlots.current.readerChrome(state) }
}

/**
 * The bundled Default-Renderer the `readerChrome`-Region (the verbatim out the alten
 * [ReaderScaffold]-Body extracted Onyx-Look): black Fullscreen-Background, Third-Tap-Zones,
 * Tap-Zones-Hints, the Chrome-Menu over the `overlay`-Region, the optional Status-Footer, the
 * lasting Info-Leisten and the Start-Hint  -  everything out [state].
 *
 * **No Animation on E-Ink:** Overlay, Footer and Tap-Zones-Hints appear immediately;
 * only the Start-Hint hides on the Smartphone per Fade, on E-Ink immediately
 * (`animation-gating`). Refresh behavior is not part of the Surface → a Pack can
 * him not circumvent; the E-Ink-Scrim remains host-forced.
 */
@Composable
fun DefaultReaderScaffold(state: ReaderScaffoldState) {
    val strings = LocalStrings.current

    // Start-Hint top centered at Open each Readers, disappears after ~1,5 s.
    var startHintVisible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(START_HINT_MILLIS)
        startHintVisible = false
    }

    Box(Modifier.fillMaxSize().background(state.background)) {
        state.content()

        // System-Gesten-Exclusion (opt-in per Reader, host-forced): two full Rand-Stripe
        // links/right report itself at OS as Gesten-Exclusion-Region an, so a Rand-Swipe
        // to the Reader goes instead the System-Back (predictive-back) to. The OS covers
        // the Exclusion on 200dp/Edge; pure Markup (no pointerInput) → overlaid the
        // Tap-Zones conflict-free. The System-Home-Swipe (from bottom) lets itself
        // NOT deactivate (OS-Guarantee)  -  only the Back-Kanten are prevented.
        if (state.gestureExclusion) {
            Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(40.dp).systemGestureExclusion())
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(40.dp).systemGestureExclusion())
        }

        // Tap-Zones: the Geometry (Third) belongs the Host; the Reader provides per Zone only the
        // Action (declarative). `null` = the Reader treats Taps itself (Comic: Panel-Hit-Test in
        // the content-Lambda) → no Tap-Layer.
        val zones = state.tapZones
        if (zones is ReaderTapZones.HorizontalThirds) {
            // pointerInput on `Unit` keys (never new start); the each current Zones-Instance
            // over rememberUpdatedState read. Otherwise would each new HorizontalThirds-Instance
            // (data class with Lambda-Fields → never `==`, per Recompose new) the Gesten-Detector at
            // each Page new start and could a running Tap swallow.
            val currentZones = rememberUpdatedState(zones)
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            currentZones.value.dispatch(offset.x / size.width.toFloat())
                        }
                    },
            )
        }

        // Durable Info-Leisten (Roman-Page-Header/-Footer): always visible, lie under
        // the toggle­bare Chrome  -  the Menu covered at Need the Page-Header top.
        state.persistentBars?.invoke(this)

        // Tap-Zones-Hints (Background + Arrow + Last/Next Page) only at visible
        // Chrome and only for Reader with the Standard-Third-Zones (real Pages-Navigation).
        if (state.chromeVisible && state.showTapZoneHints) {
            ReaderTapZoneHints()
        }

        // Reader-Chrome-Menu behind the overlay-Slot-Region (interchangeable). Host-gated:
        // visible built. chromeVisible  -  the Visibility belongs the Host, not the Slot-Surface.
        // overlay is a BoxScope extension; the BoxScope receiver (this Box) is passed
        // explicitly via `with(this)` (the implicit receiver is not accessible in a function).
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

        // The status footer is an overlay like the top bar: only visible when the
        // chrome is visible (covering content where applicable)  -  not permanent.
        // Local val: [ReaderScaffoldState] lies in Module :ui-api, a cross-module-Property
        // is not smart-castable.
        val footer = state.footer
        if (footer != null && state.chromeVisible) {
            footer.invoke(this)
        }

        // Optional bottom sheet (host-owned mechanics, reader-provided content). Sits above the
        // footer/overlay; the scrim + motion are host-/E-Ink-enforced.
        val sheet = state.bottomSheet
        if (sheet != null) {
            ReaderBottomSheetLayer(sheet = sheet, chromeVisible = state.chromeVisible)
        }

        // Lies topmost, softens but the Chrome (otherwise overlapped Top-Bar and Hint).
        ReaderStartHint(text = strings.readerTapHint, visible = startHintVisible && !state.chromeVisible)
    }
}
