package com.inkleaf.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.inkleaf.domain.model.DisplayBehavior

/**
 * Skin tokens that **vary per device class** — the core of the token pack seam
 * (`docs/superpowers/plans/2026-06-09-ui-platform-skins.md`, P1). One host UI, three looks:
 * mono E-Ink (flat, monochrome), color E-Ink/Kaleido (flat, muted color), LCD (color + depth
 * via shadows). Structural dimensions stay in [EinkTokens]; here **only** what separates the look
 * between the classes.
 *
 * Single source of truth, derived from [LocalDisplayBehavior] in [KomgaReaderTheme] and
 * provided via [LocalDesignTokens]. Consumers read `LocalDesignTokens.current.*` —
 * **never** their own `isEink` boolean (that would cement the binary device assumption, a declared no-go).
 *
 * @property accent Accent for active states (nav bar, selection, primary buttons). mono =
 *   black/white, Kaleido = muted color, LCD = full color.
 * @property onAccent Foreground on [accent] areas (text/icon on a filled primary button).
 * @property usesShadows May the UI use elevation/shadows for depth? **LCD only.** E-Ink
 *   (mono **and** Kaleido) stays flat — depth via border (ghosting-proof). Consumers pick
 *   shadows **or** hairline border based on this.
 * @property cardElevation Shadow height for cards/elevated areas when [usesShadows]. 0 on E-Ink.
 * @property cornerRadius Corner radius for cards/tiles — slightly softer on LCD (more modern), tighter
 *   on E-Ink (clear edges read calmer on E-Ink).
 */
@Immutable
data class DesignTokens(
    val accent: Color,
    val onAccent: Color,
    val usesShadows: Boolean,
    val cardElevation: Dp,
    val cornerRadius: Dp,
)

/**
 * Provisional brand accent values (indigo, restrained — works in light **and** dark).
 * The **Kaleido value must be verified on real hardware** (the LCD preview is misleading about Kaleido's
 * saturation damping). [DesignTokensTest] only checks the mapping against these constants, not the
 * hex values — every number is a one-line change without breaking tests.
 */
internal val AccentVividLight = Color(0xFF3A5BC7)
internal val AccentVividDark = Color(0xFFB6C4FF)
internal val AccentMuted = Color(0xFF445A86)

/** App-wide provided skin tokens. Default = mono E-Ink (safest case before resolution). */
val LocalDesignTokens = staticCompositionLocalOf {
    designTokensFor(DisplayBehavior.MONO_EINK, dark = false)
}

/**
 * Pure mapping device class → [DesignTokens]. The three classes are separated by the two
 * orthogonal axes of [DisplayBehavior]:
 *
 * | class    | allowsMotion | allowsAccentColor | accent        | usesShadows |
 * |----------|--------------|-------------------|---------------|-------------|
 * | mono     | false        | false             | black/white   | false       |
 * | Kaleido  | false        | true              | muted color   | false       |
 * | LCD      | true         | true              | full color    | true        |
 *
 * The nonsensical combo `(motion, !accent)` safely falls to the mono branch (no accent).
 */
fun designTokensFor(behavior: DisplayBehavior, dark: Boolean): DesignTokens = when {
    // mono E-Ink: monochrome, flat, tight corners.
    !behavior.allowsAccentColor -> DesignTokens(
        accent = if (dark) Color.White else Color.Black,
        onAccent = if (dark) Color.Black else Color.White,
        usesShadows = false,
        cardElevation = 0.dp,
        cornerRadius = 8.dp,
    )
    // Kaleido: muted color, but still E-Ink — flat, tight corners.
    !behavior.allowsMotion -> DesignTokens(
        accent = AccentMuted,
        onAccent = Color.White,
        usesShadows = false,
        cardElevation = 0.dp,
        cornerRadius = 8.dp,
    )
    // LCD: full color, depth via shadows, softer corners.
    else -> DesignTokens(
        accent = if (dark) AccentVividDark else AccentVividLight,
        onAccent = if (dark) Color.Black else Color.White,
        usesShadows = true,
        cardElevation = 2.dp,
        cornerRadius = 12.dp,
    )
}
