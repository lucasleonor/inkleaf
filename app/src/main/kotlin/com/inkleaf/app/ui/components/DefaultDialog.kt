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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.DialogState

/**
 * Built-in default rendering of the `dialog` region in the Onyx look: **always a black border**
 * (strongBorder/outline), white surface, large radius. Replaces the bare Material `AlertDialog`.
 * Title on top, content centered, actions at the bottom, full width split (dismiss left, confirm
 * right — or a single full-width button when [DialogState.singleAction]). Exactly one modal at a
 * time. No animation (host-enforced E-Ink invariant).
 *
 * App dialogs use [com.inkleaf.ui.catalog.dialog.AdaptiveDialog] directly; this renderer serves
 * the `dialog` UI slot seam ([com.inkleaf.ui.slots.LocalResolvedSlots]).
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
 * The shared modal action button (request 2026-06-17): the ONE flat button style for the dialog
 * footer, matching the settings segmented buttons — square-ish 8dp corners (not a Material pill),
 * hairline border when outlined, filled in the device accent (mono E-Ink = black) when [filled].
 * Secondary outlined, primary filled. [enabled] = false renders an inactive (muted, non-clickable)
 * state.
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
internal fun BoxScope.ScrollAffordance(scrollState: ScrollState) {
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
