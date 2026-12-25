package com.inkleaf.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens

/**
 * Outlined-Button in E-Ink-Look: Rand = [EinkTokens.hairline] (1.5dp, schwarz/outline) instead
 * Material-Default (≈1dp, on E-Ink hardly visible). Ensures for **uniform Line**
 * over the whole App  -  every Outlined-Button uses this Wrapper, no naked [OutlinedButton].
 *
 * **Press-Feedback (E-Ink):** the Material-Ripple is on E-Ink practical invisible, also returns
 * the Button **as it pressed is** Background/Font to (Background = Mono-Accent, Font/Icon =
 * onAccent  -  schwarz/knows). So sees the User the Tap immediately as clean, immediate
 * State (no Motion-Gimmicks, `animation-gating`/`eink-design-language`).
 */
@Composable
fun EinkOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val tokens = LocalDesignTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding,
        interactionSource = interaction,
        border = BorderStroke(EinkTokens.hairline, MaterialTheme.colorScheme.outline),
        colors = if (pressed) {
            ButtonDefaults.outlinedButtonColors(
                containerColor = tokens.accent,
                contentColor = tokens.onAccent,
            )
        } else {
            ButtonDefaults.outlinedButtonColors()
        },
        content = content,
    )
}
