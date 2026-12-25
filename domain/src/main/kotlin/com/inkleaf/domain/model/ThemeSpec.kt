package com.inkleaf.domain.model

/**
 * Full declarative theme descriptor of an external UI pack (phase 2). **Only primitives** (hex strings,
 * Int, Boolean, Float) — no Compose/ui-api types, so `domain`/`data` stay pure. Translation into
 * ColorScheme/Shapes/Typo happens only in `:app` (`UiPackSpec.toUiPackOrNull`). Every section optional.
 */
data class ThemeSpec(
    val light: ColorRolesSpec? = null,
    val dark: ColorRolesSpec? = null,
    val cornerRadiusDp: Int? = null,
    val elevation: Boolean? = null,
    val typography: TypoSpec? = null,
) {
    /** true when at least one color mode is supplied (otherwise the theme color layer is empty). */
    val hasColors: Boolean get() = light != null || dark != null
}

/** The eight color roles a pack may set per mode (exactly the ones the in-tree AuroraPack sets).
 *  All as `#RRGGBB` hex strings, all optional (missing → host default of the mode). `navDock` = bottom nav surface. */
data class ColorRolesSpec(
    val background: String? = null,
    val surface: String? = null,
    val navDock: String? = null,
    val accent: String? = null,
    val onAccent: String? = null,
    val onBackground: String? = null,
    val onSurfaceVariant: String? = null,
    val outline: String? = null,
)

/** Typography tuning as data: font weights (100..900) + headline tracking in em. No font files (YAGNI). */
data class TypoSpec(
    val headlineWeight: Int? = null,
    val titleWeight: Int? = null,
    val headlineTrackingEm: Float? = null,
)
