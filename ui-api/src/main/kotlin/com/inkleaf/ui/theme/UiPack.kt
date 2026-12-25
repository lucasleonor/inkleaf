package com.inkleaf.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inkleaf.domain.model.DisplayBehavior

/**
 * A **UI pack** is the complete look of a device class: ColorScheme (light+dark), skin
 * [DesignTokens], shapes and typography. The first real contract of the modular UI
 * (`big-picture-and-goals.md` → ui-modularity, "theme first, layout after"): the three platforms
 * are **three packs behind a seam**, not a fork of the UI tree. A later community/plugin pack
 * implements exactly this interface; the host ([KomgaReaderTheme]) selects and renders — the
 * E-Ink invariants (motion/shadows) remain **host-enforced**, never pack-determined.
 *
 * The contract now lives in the `:ui-api` module (A1), but is **not yet ABI-frozen/versioned** —
 * freezing (the counterpart to `plugin-api`) comes with the external pack loader (L1/L2).
 */
interface UiPack {
    /** Stable identifier (for selection/registry; later pack identity). */
    val id: String

    /** Material color scheme of the class. mono = pure B/W; Kaleido = paper + muted accent; LCD = full scheme. */
    fun colorScheme(dark: Boolean): ColorScheme

    /** Skin tokens (accent, shadows/elevation, edges) — see [DesignTokens]. */
    fun designTokens(dark: Boolean): DesignTokens

    /** Corner shapes — E-Ink tight, LCD softer. */
    val shapes: Shapes

    /** Typography — E-Ink raises weights (readability without sub-pixel); LCD may be lighter. */
    val typography: Typography
}

// ── Shapes ──────────────────────────────────────────────────────────────────

private val EinkShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
)

private val SoftShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

// ── Typografie ──────────────────────────────────────────────────────────────

private val Base = Typography()

/**
 * E-Ink typography: Material default (400) looks too faint on E-Ink at small sizes — raise weights
 * centrally. On LCD (sub-pixel smoothing) that is not needed → [Base] there.
 */
private val EinkTypography = Base.copy(
    bodyLarge = Base.bodyLarge.copy(fontWeight = FontWeight.Medium),
    bodyMedium = Base.bodyMedium.copy(fontWeight = FontWeight.Medium),
    bodySmall = Base.bodySmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.Bold),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = Base.labelSmall.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
)

// ── Mono E-Ink ────────────────────────────────────────────────────────────────

private val MonoLight = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFE8E8E8),
    onSurfaceVariant = Color(0xFF222222),
    outline = Color.Black,
    outlineVariant = Color(0xFF777777),
)

private val MonoDark = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFFDDDDDD),
    outline = Color.White,
    outlineVariant = Color(0xFF8A8A8A),
)

/**
 * mono E-Ink: maximum contrast, only black/white/gray, no accent color, flat (depth via
 * border). Mandatory look on mono devices (`eink-design-language.md`).
 */
val MonoEinkPack: UiPack = object : UiPack {
    override val id = "mono-eink"
    override fun colorScheme(dark: Boolean) = if (dark) MonoDark else MonoLight
    override fun designTokens(dark: Boolean) =
        designTokensFor(DisplayBehavior(allowsMotion = false, allowsAccentColor = false), dark)
    override val shapes = EinkShapes
    override val typography = EinkTypography
}

// ── Farb-E-Ink (Kaleido) ──────────────────────────────────────────────────────

// Paper look like mono (white/black surfaces, strong borders — E-Ink needs contrast), but with a
// muted accent as primary color + very light container. Flat (Kaleido ghosts on motion).
private val KaleidoLight = MonoLight.copy(
    primary = AccentMuted,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE1F0),
    onPrimaryContainer = Color(0xFF101A2E),
    secondary = AccentMuted,
    onSecondary = Color.White,
    tertiary = AccentMuted,
    onTertiary = Color.White,
)

private val KaleidoDark = MonoDark.copy(
    primary = Color(0xFF9FB0D8),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF2A3550),
    onPrimaryContainer = Color(0xFFDDE1F0),
    secondary = Color(0xFF9FB0D8),
    onSecondary = Color.Black,
    tertiary = Color(0xFF9FB0D8),
    onTertiary = Color.Black,
)

/**
 * Color E-Ink (Boox Kaleido): paper surfaces like mono, but a **muted** accent is allowed — the
 * Kaleido layer damps saturation anyway. Still flat + motion-free (E-Ink). The real target device
 * (Go Color 7) falls here.
 */
val KaleidoPack: UiPack = object : UiPack {
    override val id = "kaleido"
    override fun colorScheme(dark: Boolean) = if (dark) KaleidoDark else KaleidoLight
    override fun designTokens(dark: Boolean) =
        designTokensFor(DisplayBehavior(allowsMotion = false, allowsAccentColor = true), dark)
    override val shapes = EinkShapes
    override val typography = EinkTypography
}

// ── LCD (Phone/Tablet) ────────────────────────────────────────────────────────

// Full, modern Material-3 indigo scheme: tinted surfaces/containers, softer edges, lighter
// typography, depth via shadows. This is where the motion/color path shines.
private val LcdLight = lightColorScheme(
    primary = AccentVividLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE1FF),
    onPrimaryContainer = Color(0xFF001257),
    secondary = Color(0xFF595E72),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDEE2F9),
    onSecondaryContainer = Color(0xFF161B2C),
    tertiary = Color(0xFF75546F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD7F5),
    onTertiaryContainer = Color(0xFF2C122A),
    background = Color(0xFFFBF8FF),
    onBackground = Color(0xFF1A1B21),
    surface = Color(0xFFFBF8FF),
    onSurface = Color(0xFF1A1B21),
    surfaceVariant = Color(0xFFE2E1EC),
    onSurfaceVariant = Color(0xFF45464F),
    outline = Color(0xFF767680),
    outlineVariant = Color(0xFFC6C6D0),
)

private val LcdDark = darkColorScheme(
    primary = AccentVividDark,
    onPrimary = Color(0xFF002584),
    primaryContainer = Color(0xFF1B3CA8),
    onPrimaryContainer = Color(0xFFDDE1FF),
    secondary = Color(0xFFC2C6DD),
    onSecondary = Color(0xFF2B3042),
    secondaryContainer = Color(0xFF424659),
    onSecondaryContainer = Color(0xFFDEE2F9),
    tertiary = Color(0xFFE3BADB),
    onTertiary = Color(0xFF432740),
    tertiaryContainer = Color(0xFF5C3F58),
    onTertiaryContainer = Color(0xFFFFD7F5),
    background = Color(0xFF121318),
    onBackground = Color(0xFFE3E1E9),
    surface = Color(0xFF121318),
    onSurface = Color(0xFFE3E1E9),
    surfaceVariant = Color(0xFF45464F),
    onSurfaceVariant = Color(0xFFC6C6D0),
    outline = Color(0xFF90909A),
    outlineVariant = Color(0xFF45464F),
)

/**
 * LCD phone/tablet: full modern color scheme (tinted surfaces/containers), soft edges,
 * lighter typography, depth via shadows + motion allowed. The "on a tablet it may be pretty" look.
 */
val LcdPack: UiPack = object : UiPack {
    override val id = "lcd"
    override fun colorScheme(dark: Boolean) = if (dark) LcdDark else LcdLight
    override fun designTokens(dark: Boolean) =
        designTokensFor(DisplayBehavior(allowsMotion = true, allowsAccentColor = true), dark)
    override val shapes = SoftShapes
    override val typography = Base
}

// ── Auswahl ───────────────────────────────────────────────────────────────────

/**
 * Selects the built-in pack for the device class (two orthogonal axes). The nonsensical combo
 * `(motion, !accent)` safely falls to mono. Pure function → unit-testable.
 */
fun packFor(behavior: DisplayBehavior): UiPack = when {
    !behavior.allowsAccentColor -> MonoEinkPack
    !behavior.allowsMotion -> KaleidoPack
    // Aurora is the modern mobile look for the LCD class. LcdPack is NOT reachable here anymore, but remains
    // registered via `UiPackRegistry.byId("lcd")` as a manual selection/future option (no runtime fallback).
    else -> AuroraPack
}

/** Active pack, app-wide. Default = mono E-Ink (safest case before resolution). */
val LocalUiPack = staticCompositionLocalOf { MonoEinkPack }
