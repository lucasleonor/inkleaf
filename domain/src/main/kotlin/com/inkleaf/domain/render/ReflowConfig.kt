package com.inkleaf.domain.render

/** Text alignment in the reflow layout. */
enum class TextAlign { LEFT, JUSTIFY }

/** Hyphenation: off, or for a concrete language (BCP-47, e.g. "de"). */
sealed interface Hyphenation {
    data object Off : Hyphenation
    data class Language(val lang: String) : Hyphenation
}

/** Page margins in pixels. */
data class Margins(val top: Int, val bottom: Int, val left: Int, val right: Int) {
    // 25 instead of 24: crengine-ng (propsUpdateDefaults/limitValueList) only allows listed
    // px values and silently resets unlisted ones to 8. 25 is listed, 24 is not.
    companion object { val NORMAL = Margins(25, 25, 25, 25) }
}

/**
 * Typography settings for re-laying out a reflowable document.
 * Engine-neutral: each engine maps them onto its own layout.
 */
data class ReflowConfig(
    val fontSizeEm: Float = 1.0f,
    val lineHeight: Float = 1.0f,
    val margin: Margins = Margins.NORMAL,
    val fontFamily: String = "Literata",
    val textAlign: TextAlign = TextAlign.JUSTIFY,
    val hyphenation: Hyphenation = Hyphenation.Off,
    /** Base font weight (crengine `font.face.base.weight`): 400 = normal, higher = bolder. */
    val fontWeight: Int = 400,
    /** Dark mode for the reader content: inverted page background/text colors. */
    val darkMode: Boolean = false,
    /** false = respect publisher stylesheets (no typography override, neither via user CSS nor engine properties). */
    val overrideStyles: Boolean = true,
) {
    companion object { val DEFAULT = ReflowConfig() }
}
