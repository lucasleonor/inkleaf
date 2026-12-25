package com.inkleaf.app.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.DialogState
import com.inkleaf.ui.slots.LocalResolvedSlots

/**
 * Thinner Host-Wrapper: builds the [DialogState]-Surface out the Parameters and delegated to the
 * resolved `dialog`-Region ([LocalResolvedSlots]). Missing in active Pack a Dialog-Slot, renders
 * the Default ([DefaultDialog], the todays Onyx-Look). So remains **each** Call unchanged,
 * while the Dialog-Look over the Slot-Seam interchangeable becomes (DRY, analog `DefaultHomeHeader`).
 */
@Composable
fun EinkModal(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    confirmEnabled: Boolean = true,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = DialogState(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        dismissLabel = dismissLabel,
        confirmEnabled = confirmEnabled,
        headerAction = headerAction,
        content = content,
    )
    LocalResolvedSlots.current.dialog(state)
}

/**
 * Bundled Default-Rendering the `dialog`-Region in Onyx-Look: **always black Rand**
 * (strongBorder/outline), white Surface, large Radius. Replaces the naked Material `AlertDialog`.
 * Title top, Content centered, Actions bottom, full-wide shared (Cancel links, Confirm right).
 * Exact a Modal simultaneously. No Animation (host-forced E-Ink-Invariant).
 */
@Composable
fun DefaultDialog(state: DialogState) {
    Dialog(onDismissRequest = state.onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    EinkTokens.strongBorder,
                    MaterialTheme.colorScheme.outline,
                    MaterialTheme.shapes.large,
                ),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Sticky-Title; optional Header-Action (e.g. "+") right. Empty Title without Action
                // → Header omitted quite (compact Modal).
                if (state.title.isNotBlank() || state.headerAction != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(state.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        state.headerAction?.invoke()
                    }
                }
                state.content(this)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlatActionButton(state.dismissLabel, filled = false, onClick = state.onDismiss, modifier = Modifier.weight(1f))
                    FlatActionButton(state.confirmLabel, filled = true, onClick = state.onConfirm, enabled = state.confirmEnabled, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Read-only-Modal in Onyx-Look: Title links, **only a X top right** to Close,
 * below the Content. For pure Infos (e.g. Preset-Values display) without Action.
 */
@Composable
fun EinkInfoDialog(
    title: String,
    onDismiss: () -> Unit,
    closeLabel: String,
    modifier: Modifier = Modifier,
    contentSpacing: Dp = 12.dp,
    widthFraction: Float = 0.6f,
    content: @Composable ColumnScope.() -> Unit,
) {
    // usePlatformDefaultWidth=false + narrow Surface → compact, content-appropriate Modal
    // (the Default-Dialog would for the few Values unnecessary wide).
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = modifier
                .fillMaxWidth(widthFraction)
                .border(
                    EinkTokens.strongBorder,
                    MaterialTheme.colorScheme.outline,
                    MaterialTheme.shapes.large,
                ),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(20.dp)) {
                // Sticky Header: Title links, X right.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(AppIcons.Close, contentDescription = closeLabel, modifier = Modifier.size(22.dp))
                    }
                }
                // Scrolling Body with Scroll-Affordance: long Contents (Typo/TOC/Search)
                // stay reachable; right signals a Indicator the Scroll.
                val scrollState = rememberScrollState()
                Box(Modifier.heightIn(max = 560.dp).padding(top = 12.dp)) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            // Space right for the Scroll-Indicator reserve.
                            .padding(end = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(contentSpacing),
                        content = content,
                    )
                    ScrollAffordance(scrollState)
                }
            }
        }
    }
}

/**
 * Compact Yes/No-Confirm in Onyx-Look  -  narrower as [EinkModal] (the full Sticky-Header/
 * Footer-Scaffold with scrolling Body for reach Content). For short Decisions (Leave,
 * Delete): **black Rand** (strongBorder/outline), white Surface, compact [titleMedium]-Title,
 * optional [message], below two same wide Buttons (Cancel links, Confirm right).
 * Streng S/W (host-forced E-Ink-Invariant), no Animation. Exact a Modal simultaneously.
 */
@Composable
fun EinkConfirmDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit,
    message: String? = null,
    widthFraction: Float = 0.62f,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .border(EinkTokens.strongBorder, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (message != null) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlatActionButton(dismissLabel, filled = false, onClick = onDismiss, modifier = Modifier.weight(1f))
                    FlatActionButton(confirmLabel, filled = true, onClick = onConfirm, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * The shared modal action button (request 2026-06-17): the ONE flat button style for every dialog
 * footer ([DefaultDialog] + [EinkConfirmDialog]), matching the settings segmented buttons  - 
 * square-ish 8dp corners (not a Material pill), hairline border when outlined, filled in the device
 * accent (mono E-Ink = black) when [filled]. Secondary outlined, primary filled. [enabled] = false
 * renders an inactive (muted, non-clickable) state. Keeping all modal footers on this one button
 * makes the look sustainable  -  restyle here, every dialog follows.
 */
@Composable
private fun FlatActionButton(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = LocalDesignTokens.current
    val shape = RoundedCornerShape(8.dp)
    val surface = when {
        !enabled -> Modifier.border(EinkTokens.hairline, MaterialTheme.colorScheme.outlineVariant, shape)
        filled -> Modifier.background(tokens.accent)
        else -> Modifier.border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, shape)
    }
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .then(surface)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                filled -> tokens.onAccent
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

/**
 * Scroll-Direction-Display am right Rand the Dialog-Bodies, over [LocalEinkMode] gated:
 * **E-Ink** shows static Chevrons (top ▲ if after top scrollbar, bottom ▼ if after
 * bottom scrollbar  -  am Start only ▼, am Ende only ▲, centered both). **Smartphone** shows
 * a sleek Custom-Scrollbar. Nothing, if the Content complete fits.
 */
@Composable
private fun BoxScope.ScrollAffordance(scrollState: ScrollState) {
    if (scrollState.maxValue == 0) return
    // Indicators ragen in the Dialog-Padding into → closer am right Rand.
    val toEdge = Modifier.offset(x = 12.dp)
    if (LocalEinkMode.current) {
        if (scrollState.value > 0) {
            Icon(
                AppIcons.ChevronUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.TopEnd).then(toEdge).size(22.dp),
            )
        }
        if (scrollState.value < scrollState.maxValue) {
            Icon(
                AppIcons.ChevronDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.BottomEnd).then(toEdge).size(22.dp),
            )
        }
    } else {
        CustomScrollbar(scrollState, Modifier.align(Alignment.CenterEnd).then(toEdge).fillMaxHeight())
    }
}

/** Sleek Custom-Scrollbar (Smartphone): Thumb proportional to Visibility, no Stock-Control. */
@Composable
private fun CustomScrollbar(scrollState: ScrollState, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val viewportPx = constraints.maxHeight
        val contentPx = viewportPx + scrollState.maxValue
        if (contentPx <= viewportPx) return@BoxWithConstraints
        val thumbHeight = maxHeight * (viewportPx.toFloat() / contentPx.toFloat())
        val posFraction = scrollState.value.toFloat() / scrollState.maxValue
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(y = (maxHeight - thumbHeight) * posFraction)
                .width(4.dp)
                .height(thumbHeight)
                .background(MaterialTheme.colorScheme.onSurface, RoundedCornerShape(2.dp)),
        )
    }
}
