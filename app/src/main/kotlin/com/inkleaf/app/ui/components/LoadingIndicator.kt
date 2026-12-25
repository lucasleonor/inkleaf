package com.inkleaf.app.ui.components

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.domain.model.DisplayBehavior

/**
 * App-wide provided Devices-Behavior (two orthogonal Axes: Motion ⟂ Accent).
 * Becomes in `MainActivity` out Display-Mode + `EinkController.capabilities` derived
 * ([com.inkleaf.domain.model.displayBehaviorFor]). Default = mono E-Ink (safest Fall).
 */
val LocalDisplayBehavior = staticCompositionLocalOf { DisplayBehavior.MONO_EINK }

/**
 * App-wide provided Display-Mode: `true` = E-Ink (= no Motion). **Derived
 * thin Bridge** over [LocalDisplayBehavior] (`!allowsMotion`), so existing Animations-
 * Gates unchanged continue. New, color-sensitive Place read instead
 * [LocalDisplayBehavior]`.allowsAccentColor`. Default `true` (E-Ink), fitting to Device.
 */
val LocalEinkMode = staticCompositionLocalOf { true }

/**
 * Loading, the the E-Ink-Mode respects (Single Source of Truth for Load):
 * on E-Ink a **static "Loads…"-Text** (no ghosting Spinner), in Smartphone-
 * Mode the animated [CircularProgressIndicator]. [onDark] for light Font/Spinner
 * on dark Background (Reader-Fullscreen).
 */
@Composable
fun LoadingIndicator(
    modifier: Modifier = Modifier,
    onDark: Boolean = false,
    strokeWidth: Dp? = null,
) {
    if (LocalEinkMode.current) {
        Text(
            LocalStrings.current.loading,
            color = if (onDark) Color.White else MaterialTheme.colorScheme.onSurface,
        )
        return
    }
    when {
        onDark -> CircularProgressIndicator(modifier = modifier, color = Color.White)
        strokeWidth != null -> CircularProgressIndicator(modifier = modifier, strokeWidth = strokeWidth)
        else -> CircularProgressIndicator(modifier = modifier)
    }
}
