package com.inkleaf.app.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.ReaderOverlayState
import kotlinx.coroutines.delay
import java.time.LocalTime

/**
 * Background-Color for the toggle­bare Reader-Overlays (Top-Menu, easier
 * Status-Footer, Tap-Zones-Chips). Over [LocalEinkMode] gated
 * (`animation-gating`/`eink-design-language`): On E-Ink **opaque** (hard, no
 * Show  -  calmer, ghosting-arm), on Smartphone with [transparentAlpha]
 * translucent, so the Content visible remains.
 */
@Composable
fun readerOverlayScrim(base: Color, transparentAlpha: Float): Color =
    if (LocalEinkMode.current) base else base.copy(alpha = transparentAlpha)

/**
 * Default-Onyx-Renderer the Reader-Chrome-Menu, the **over** the Content floats (no Reflow).
 * Back-Button links; right first the reader-specific [ReaderOverlayState.actions]
 * (Table, Search, Typography, …), then the **shared** Shortcuts
 * [ReaderOverlayState.onHome] (Library) and [ReaderOverlayState.onSettings] (Settings) quite
 * right. The shared buttons live here in exactly one place
 * (`shared-structure-before-variants`)  -  no Reader builds they itself.
 *
 * `BoxScope`-Extension, because the Bar itself per `Modifier.align(Alignment.TopCenter)` in
 * Reader-`Box` positioned. The Visibility gated the Host ([ReaderScaffold]). Background over
 * [readerOverlayScrim]: E-Ink opaque schwarz, Smartphone semi-transparent.
 */
@Composable
fun BoxScope.DefaultReaderOverlay(state: ReaderOverlayState) {
    val strings = LocalStrings.current
    Row(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(readerOverlayScrim(Color.Black, 0.45f))
            .displayCutoutPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = state.onBack) {
            Icon(AppIcons.Back, contentDescription = "Back", tint = Color.White)
        }
        Text(
            text = state.title,
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        // Only the reader-specific Actions (Table, Search, Typography, …),
        // then the shared Shortcuts Home + Settings quite right  -  over all Reader same.
        state.actions(this)
        IconButton(onClick = state.onHome) {
            Icon(
                AppIcons.Home,
                contentDescription = strings.readerHome,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
        IconButton(onClick = state.onSettings) {
            Icon(
                AppIcons.Settings,
                contentDescription = strings.readerSettings,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/**
 * Easier toggle­barer Status-Footer (Page X / N) for Paged/Webtoon/Epub. Floats am
 * lower Rand, Background over [readerOverlayScrim] (E-Ink opaque).
 *
 * [dark] = `true` for Reader with black Background (black Bar, white Font),
 * `false` for light Reader (gray Bar, black Font).
 */
@Composable
fun BoxScope.ReaderStatusBar(text: String, dark: Boolean) {
    val base = if (dark) Color.Black else Color.LightGray
    Text(
        text = text,
        color = if (dark) Color.White else Color.Black,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 16.dp)
            .background(readerOverlayScrim(base, 0.6f))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/**
 * Durable, thin **Info-Bar** for the Roman-Reader  -  the shared Basis from
 * Page-Header and Page-Footer (DRY). Links [start], right [end], in Stretch.
 * A Hairline-Divider to Content ([dividerOnTop] = Footer top, Header bottom).
 *
 * Replaces the engine-own crengine-Stripe through a E-Ink-compliant, flat Bar
 * (white Area, black Font, Hairline instead Shadow). On E-Ink opaque, on
 * Smartphone slightly translucent.
 */
@Composable
fun BoxScope.ReaderInfoBar(
    align: Alignment,
    dividerOnTop: Boolean,
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
    center: (@Composable () -> Unit)? = null,
) {
    val divider = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.align(align).fillMaxWidth()) {
        if (dividerOnTop) Hairline(divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(readerOverlayScrim(Color.White, 0.85f))
                .displayCutoutPadding()
                .padding(horizontal = BAR_INSET, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (center != null) {
                // [start] (Chapter) links content-wide (capped, shortens with …), [end] (Page) right
                // content-wide; **only** the [center] (Bar) carries Weight and fills so the whole
                // Center between the both Labels  -  so sticks the Bar not links, but sits
                // centered, and the Page stands quite right. Gap to both Labels.
                Box(Modifier.widthIn(max = LABEL_MAX)) { start() }
                Spacer(Modifier.width(BAR_GAP))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { center() }
                Spacer(Modifier.width(BAR_GAP))
                end()
            } else {
                // [start] fills the Wide (left-aligned, shortens with …); [end] sits so
                // aligned am right Rand  -  with same Spacing how [start] links (BAR_INSET).
                Box(Modifier.weight(1f)) { start() }
                end()
            }
        }
        if (!dividerOnTop) Hairline(divider)
    }
}

/** Common horizontal Rand-Spacing the Info-Bar  -  links how right identical. */
private val BAR_INSET = 14.dp

/** Spacing between the Pages-Labels and the Progress in Footer-Mittel-Slot. */
private val BAR_GAP = 12.dp

/** Upper for the left Chapter-Label, so a long Title the Bar not displaced. */
private val LABEL_MAX = 160.dp

@Composable
private fun Hairline(color: Color) {
    Box(Modifier.fillMaxWidth().height(EinkTokens.hairline).background(color))
}

/**
 * Black Font on the white Info-Bar  -  common Style for Header-/Footer-Slots.
 * `bodyMedium` + SemiBold: a Tick larger/dicker as the Material-Default, so the
 * thin Page-Header/-Footer on E-Ink good readable remains.
 */
@Composable
fun ReaderInfoText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color.Black,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Current Time as `HH:mm`, the itself every updates (for the Page-Header
 * right, how the earlier crengine-Stripe). Updates exact to Minute,
 * so on E-Ink at a Refresh per Minute arises.
 */
@Composable
fun rememberClockText(): String {
    var now by remember { mutableStateOf(currentHourMinute()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = currentHourMinute()
            val secondsToNextMinute = (60 - LocalTime.now().second).coerceIn(1, 60)
            delay(secondsToNextMinute * 1000L)
        }
    }
    return now
}

private fun currentHourMinute(): String =
    LocalTime.now().let { "%02d:%02d".format(it.hour, it.minute) }

/**
 * Compact Tap-Zones-Hints in eink-ui-Look (`komga-eink-ui`): je a **smaller Chip**
 * (white Area, black Frame, Arrow over Label) centered am left/right Rand  - 
 * **not** the whole Third covering. Shows the Leaves-Direction + Last/Next
 * Page. Becomes only at visible Chrome faded.
 *
 * **Not interactive** (no `pointerInput`): the lying Tap-Zones the
 * [ReaderScaffold] stay active  -  the Chips are pure Orientation.
 */
@Composable
fun BoxScope.ReaderTapZoneHints() {
    val strings = LocalStrings.current
    TapZoneChip(
        modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp),
        icon = AppIcons.Back,
        label = strings.readerPrevPage,
    )
    TapZoneChip(
        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp),
        icon = AppIcons.Forward,
        label = strings.readerNextPage,
    )
}

@Composable
private fun TapZoneChip(modifier: Modifier, icon: ImageVector, label: String) {
    // Schwarz with whiter Font how the Top-Overlay, over [readerOverlayScrim]
    // device-gated (E-Ink opaque, Smartphone translucent).
    Column(
        modifier = modifier
            .background(readerOverlayScrim(Color.Black, 0.6f), RoundedCornerShape(EinkTokens.tileRadius))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
        Text(label, color = Color.White, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Short Start-Hint top centered, the at Open each Readers thereof remembers, that
 * the Menu per Tip in the Center a-/hidden becomes. Disappears after ~1,5 s.
 *
 * Animation over [LocalEinkMode] gated (`animation-gating`): Smartphone hides per
 * Fade a/out, E-Ink switches **immediately** (no Ghosting through animated Fade).
 */
@Composable
fun BoxScope.ReaderStartHint(text: String, visible: Boolean) {
    val align = Modifier
        .align(Alignment.TopCenter)
        .displayCutoutPadding()
        .padding(top = 24.dp)
    val pill: @Composable () -> Unit = {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .background(Color.Black, RoundedCornerShape(8.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
    if (LocalEinkMode.current) {
        if (visible) Box(align) { pill() }
    } else {
        AnimatedVisibility(visible = visible, modifier = align, enter = fadeIn(), exit = fadeOut()) { pill() }
    }
}

/**
 * Standard action icon that switches between reading modes  -  used by all readers
 * in the overlay on the right. Holds the identical [AppIcons.ReaderMode] glyph at
 * one place. Callers that need a visually distinct action (e.g. the spread toggle,
 * which must not render the same glyph as the mode toggle on the icon-only e-ink
 * chrome) pass their own [icon].
 */
@Composable
internal fun ReaderModeAction(
    onToggleMode: () -> Unit,
    contentDescription: String,
    icon: ImageVector = AppIcons.ReaderMode,
) {
    IconButton(onClick = onToggleMode) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White)
    }
}
