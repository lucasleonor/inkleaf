package com.komgareader.domain.render

/** Textausrichtung im Reflow-Layout. */
enum class TextAlign { LEFT, JUSTIFY }

/** Silbentrennung: aus oder für eine konkrete Sprache (BCP-47, z.B. "de"). */
sealed interface Hyphenation {
    data object Off : Hyphenation
    data class Language(val lang: String) : Hyphenation
}

/** Seitenränder in Pixeln. */
data class Margins(val top: Int, val bottom: Int, val left: Int, val right: Int) {
    // 25 statt 24: crengine-ng (propsUpdateDefaults/limitValueList) erlaubt nur gelistete
    // px-Werte und setzt nicht gelistete still auf 8 zurück. 25 ist gelistet, 24 nicht.
    companion object { val NORMAL = Margins(25, 25, 25, 25) }
}

/**
 * Typografie-Einstellungen für das Re-Layout eines reflowbaren Dokuments.
 * Engine-neutral: die jeweilige Engine setzt sie in ihr eigenes Layout um.
 */
data class ReflowConfig(
    val fontSizeEm: Float = 1.0f,
    val lineHeight: Float = 1.0f,
    val margin: Margins = Margins.NORMAL,
    val fontFamily: String = "Literata",
    val textAlign: TextAlign = TextAlign.JUSTIFY,
    val hyphenation: Hyphenation = Hyphenation.Off,
    /** Grundstärke der Schrift (crengine `font.face.base.weight`): 400 = normal, höher = dicker. */
    val fontWeight: Int = 400,
    /** Farbschema des Inhalts (Hintergrund/Text). */
    val colors: ReaderColors = ReaderColors.LIGHT,
    /** false = Verlags-Stylesheets respektieren (keine Typografie-Überschreibung — weder per User-CSS noch per Engine-Properties). */
    val overrideStyles: Boolean = true,
) {
    companion object { val DEFAULT = ReflowConfig() }
}

/**
 * Farbschema des Reader-Inhalts (Hintergrund/Vordergrund als #RRGGBB).
 * Per-Theme-Presets; die Engine setzt sie als User-CSS auf `html, body` (Hintergrund)
 * und gängige Text-Container (Vordergrund).
 */
data class ReaderColors(val background: String, val foreground: String) {
    companion object {
        val LIGHT = ReaderColors("#FFFFFF", "#000000")
        val SEPIA = ReaderColors("#F4ECD8", "#5B4636")
        val GRAY = ReaderColors("#D8D8D8", "#1A1A1A")
        val DARK = ReaderColors("#121212", "#E8E8E8")
        val TRUE_BLACK = ReaderColors("#000000", "#FFFFFF")

        fun byName(name: String): ReaderColors = when (name) {
            "SEPIA" -> SEPIA
            "GRAY" -> GRAY
            "DARK" -> DARK
            "TRUE_BLACK" -> TRUE_BLACK
            else -> LIGHT
        }
    }
}
