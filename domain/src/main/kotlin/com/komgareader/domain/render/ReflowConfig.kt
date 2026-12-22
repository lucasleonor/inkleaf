package com.komgareader.domain.render

/** Textausrichtung im Reflow-Layout. */
enum class TextAlign { LEFT, JUSTIFY }

/** Silbentrennung: aus oder für eine konkrete Sprache (BCP-47, z.B. "de"). */
sealed interface Hyphenation {
    data object Off : Hyphenation
    data class Language(val lang: String) : Hyphenation
}

/** Seitenränder in Pixeln (engine-level, aufgelöst aus [MarginPercents]). */
data class Margins(val top: Int, val bottom: Int, val left: Int, val right: Int) {
    // 25 statt 24: crengine-ng (propsUpdateDefaults/limitValueList) erlaubt nur gelistete
    // px-Werte und setzt nicht gelistete still auf 8 zurück. 25 ist gelistet, 24 nicht.
    companion object { val NORMAL = Margins(25, 25, 25, 25) }
}

/**
 * Seitenränder als **Prozent des Viewports** (0–25): top/bottom relativ zur Höhe,
 * left/right relativ zur Breite. So skaliert der Rand mit der Bildschirmgröße
 * (13.3" E-Ink bekommt proportionale statt px-gefrorene Ränder).
 * [toPx] rechnet auf die vom crengine erlaubte px-Liste um.
 */
data class MarginPercents(val top: Int, val bottom: Int, val left: Int, val right: Int) {
    fun toPx(viewportWidth: Int, viewportHeight: Int): Margins {
        fun snap(v: Int) = ALLOWED_PX.minBy { kotlin.math.abs(it - v) }.coerceAtLeast(ALLOWED_PX.first())
        return Margins(
            top = snap(viewportHeight * top / 100),
            bottom = snap(viewportHeight * bottom / 100),
            left = snap(viewportWidth * left / 100),
            right = snap(viewportWidth * right / 100),
        )
    }

    companion object {
        val NORMAL = MarginPercents(4, 4, 5, 5)
        /**
         * Von crengine-ng in `limitValueList` gelistete px-Werte für page.margin.* —
         * nicht gelistete Werte werden still auf 8 zurückgesetzt (siehe NovelSettings).
         * Byte-verifiziert gegen die gebündelte libcrengine-ng.a: die Engine-Liste ist
         * {8..16, 20, 25, 30, 40, 50, 60, 80, 100, 130, 150, 200, 300} — 75 und 125 sind
         * NICHT gelistet (snap auf sie würde die Engine still auf 8 zurücksetzen).
         */
        val ALLOWED_PX = listOf(8, 9, 10, 11, 12, 13, 14, 15, 16, 20, 25, 30, 40, 50, 60, 80, 100, 130, 150, 200, 300)
    }
}

/**
 * Typografie-Einstellungen für das Re-Layout eines reflowbaren Dokuments.
 * Engine-neutral: die jeweilige Engine setzt sie in ihr eigenes Layout um.
 */
data class ReflowConfig(
    val fontSizeEm: Float = 1.0f,
    val lineHeight: Float = 1.0f,
    /** Ränder als % des Viewports; die Engine rechnet sie in px um. */
    val marginPercent: MarginPercents = MarginPercents.NORMAL,
    val fontFamily: String = "Literata",
    val textAlign: TextAlign = TextAlign.JUSTIFY,
    val hyphenation: Hyphenation = Hyphenation.Off,
    /** Grundstärke der Schrift (crengine `font.face.base.weight`): 400 = normal, höher = dicker. */
    val fontWeight: Int = 400,
    /** Wortabstand in em (0 = Buch-Default). */
    val wordSpacingEm: Float = 0f,
    /** Buchstabenabstand (Tracking) in em (0 = Buch-Default). */
    val letterSpacingEm: Float = 0f,
    /** Erstzeileneinzug in em (0 = Buch-Default, -1 = explizit aus). */
    val paragraphIndentEm: Float = 0f,
) {
    companion object { val DEFAULT = ReflowConfig() }
}
