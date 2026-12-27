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
 * Thin host wrapper: builds the [DialogState] surface from the parameters and delegates to the
 * resolved `dialog` region ([LocalResolvedSlots]). If the active pack has no dialog slot, the
 * default ([DefaultDialog], the current Onyx look) renders. This keeps **every** call site
 * unchanged while the dialog look stays swappable via the slot seam (DRY, like `DefaultHomeHeader`).
 *
 * @param onDismiss Handler for system dismiss (back button / tap outside). Optional: when null it
 * falls back to [onConfirm], so single-action dialogs close the same way everywhere.
 * @param dismissLabel Label of the secondary (dismiss) footer button. When null, the dialog
 * shows a single full-width action button ([confirmLabel]/[onConfirm]) — e.g. for read-only
 * modals where dismiss and confirm would be identical.
 */
@Composable
fun EinkModal(
    title: String,
    onDismiss: (() -> Unit)? = null,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String? = null,
    confirmEnabled: Boolean = true,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    LocalResolvedSlots.current.dialog(
        modalDialogState(title, onDismiss, confirmLabel, onConfirm, dismissLabel, confirmEnabled, headerAction, content),
    )
}

/**
 * Pure mapping from [EinkModal] parameters to the [DialogState] surface: a null [dismissLabel]
 * means a single full-width action button, and a null [onDismiss] falls back to [onConfirm] so
 * back button / tap-outside behave like the single button. Extracted for unit testing.
 */
internal fun modalDialogState(
    title: String,
    onDismiss: (() -> Unit)?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String?,
    confirmEnabled: Boolean,
    headerAction: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
): DialogState = DialogState(
    title = title,
    onDismiss = onDismiss ?: onConfirm,
    confirmLabel = confirmLabel,
    onConfirm = onConfirm,
    dismissLabel = dismissLabel ?: confirmLabel,
    confirmEnabled = confirmEnabled,
    headerAction = headerAction,
    content = content,
    singleAction = dismissLabel == null,
)

/**
 * Built-in default rendering of the `dialog` region in the Onyx look: **always a black border**
 * (strongBorder/outline), white surface, large radius. Replaces the bare Material `AlertDialog`.
 * Title on top, content centered, actions at the bottom, full width split (dismiss left, confirm
 * right — or a single full-width button when [DialogState.singleAction]). Exactly one modal at a
 * time. No animation (host-enforced E-Ink invariant).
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
                // Sticky title; optional header action (e.g. "+") on the right. Empty title without
                // an action → the header row is omitted entirely (compact modal).
                if (state.title.isNotBlank() || state.headerAction != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(state.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        state.headerAction?.invoke()
                    }
                }
                state.content(this)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Single-action dialogs skip the dismiss button; the confirm button then
                    // takes the full row width via its weight.
                    if (!state.singleAction) {
                        FlatActionButton(state.dismissLabel, filled = false, onClick = state.onDismiss, modifier = Modifier.weight(1f))
                    }
                    FlatActionButton(state.confirmLabel, filled = true, onClick = state.onConfirm, enabled = state.confirmEnabled, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Read-only modal in the Onyx look: title on the left, **only one X on the top right** to close,
 * content below. For pure info (e.g. showing preset values) without an action.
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
    // usePlatformDefaultWidth=false + narrow surface → compact, content-sized modal
    // (the default dialog would be needlessly wide for the few values).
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
                // Sticky header: title left, X right.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(AppIcons.Close, contentDescription = closeLabel, modifier = Modifier.size(22.dp))
                    }
                }
                // Scrollable body with scroll affordance: long content (typo/TOC/search)
                // stays reachable; an indicator on the right signals the scroll direction.
                val scrollState = rememberScrollState()
                Box(Modifier.heightIn(max = 560.dp).padding(top = 12.dp)) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            // Reserve space on the right for the scroll indicator.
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
 * Compact yes/no confirm in the Onyx look — narrower than [EinkModal] (which has the full
 * sticky-header/footer rig with scrolling body for rich content). For short decisions (leave,
 * delete): **black border** (strongBorder/outline), white surface, compact [titleMedium] title,
 * optional [message], below it two equally wide buttons (dismiss left, confirm right).
 * Strict B/W (host-enforced E-Ink invariant), no animation. Exactly one modal at a time.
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
 * footer ([DefaultDialog] + [EinkConfirmDialog]), matching the settings segmented buttons —
 * square-ish 8dp corners (not a Material pill), hairline border when outlined, filled in the device
 * accent (mono E-Ink = black) when [filled]. Secondary outlined, primary filled. [enabled] = false
 * renders an inactive (muted, non-clickable) state. Keeping all modal footers on this one button
 * makes the look sustainable — restyle here, every dialog follows.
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
 * Scroll-direction indicator on the right edge of the dialog body, gated on [LocalEinkMode]:
 * **E-Ink** shows static chevrons (top ▲ when scrollable up, bottom ▼ when scrollable down —
 * only ▼ at the start, only ▲ at the end, both in the middle). **Smartphone** shows a slim
 * custom scrollbar. Nothing when the content fits completely.
 */
@Composable
private fun BoxScope.ScrollAffordance(scrollState: ScrollState) {
    if (scrollState.maxValue == 0) return
    // The indicators reach into the dialog padding → closer to the right edge.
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

/** Slim custom scrollbar (smartphone): thumb proportional to the visible fraction, no stock control. */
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
