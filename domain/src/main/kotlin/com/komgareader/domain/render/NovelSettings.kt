package com.komgareader.domain.render

/**
 * Persistierte Roman-Typografie als reine Primitive (Strings/Floats), wie sie in
 * den App-Settings liegen. Engine- und UI-neutral; [toReflowConfig] ist der reine
 * Mapper auf die [ReflowConfig], die die Reflow-Engine (Naht B) versteht.
 *
 * Ränder werden als **Prozent des Viewports** gespeichert (skalieren mit der
 * Bildschirmgröße, statt px-gefroren zu sein); die Engine rechnet sie in px um.
 */
data class NovelSettings(
    val fontSizeEm: Float = 1.0f,
    val lineHeight: Float = 1.0f,
    val marginPreset: String = MARGIN_NORMAL,
    val fontFamily: String = NovelFonts.DEFAULT,
    val textAlign: String = "JUSTIFY",
    val hyphenationLang: String = "",
    val fontWeight: Int = FONT_WEIGHT_DEFAULT,
    val wordSpacingEm: Float = 0f,
    val letterSpacingEm: Float = 0f,
    val paragraphIndentEm: Float = 0f,
) {
    /** Reiner Mapper: persistierte Primitive → [ReflowConfig] (engine-neutral). */
    fun toReflowConfig(): ReflowConfig = ReflowConfig(
        fontSizeEm = fontSizeEm,
        lineHeight = lineHeight,
        marginPercent = marginPercentFor(marginPreset),
        fontFamily = fontFamily,
        textAlign = if (textAlign == "LEFT") TextAlign.LEFT else TextAlign.JUSTIFY,
        hyphenation = hyphenationLang.ifBlank { null }
            ?.let { Hyphenation.Language(it) }
            ?: Hyphenation.Off,
        fontWeight = fontWeight.coerceIn(FONT_WEIGHT_MIN, FONT_WEIGHT_MAX),
        wordSpacingEm = wordSpacingEm,
        letterSpacingEm = letterSpacingEm,
        paragraphIndentEm = paragraphIndentEm,
    )

    companion object {
        const val MARGIN_NARROW = "NARROW"
        const val MARGIN_SNUG = "SNUG"
        const val MARGIN_NORMAL = "NORMAL"
        const val MARGIN_RELAXED = "RELAXED"
        const val MARGIN_WIDE = "WIDE"
        const val MARGIN_XWIDE = "XWIDE"

        /**
         * Geordnete Liste der Margin-Preset-Keys (aufsteigend). Single source of truth
         * für den Margin-Slider.
         */
        val MARGIN_STEPS: List<String> = listOf(
            MARGIN_NARROW, MARGIN_SNUG, MARGIN_NORMAL, MARGIN_RELAXED, MARGIN_WIDE, MARGIN_XWIDE,
        )

        /** Benannte Landmarken des Sliders. */
        val MARGIN_LANDMARKS: Set<String> = setOf(
            MARGIN_NARROW, MARGIN_NORMAL, MARGIN_WIDE, MARGIN_XWIDE,
        )

        /** Schrift-Grundstärke (crengine `font.face.base.weight`): 400 = normal. */
        const val FONT_WEIGHT_DEFAULT = 400
        const val FONT_WEIGHT_MIN = 400
        const val FONT_WEIGHT_MAX = 900
        const val FONT_WEIGHT_STEP = 100

        /** Schriftgröße (em). */
        const val FONT_SIZE_MIN = 0.7f
        const val FONT_SIZE_MAX = 2.5f
        const val FONT_SIZE_STEP = 0.1f

        /** Zeilenabstand (em-Multiplikator). */
        const val LINE_HEIGHT_MIN = 0.8f
        const val LINE_HEIGHT_MAX = 2.0f
        const val LINE_HEIGHT_STEP = 0.1f

        /** Wort-/Buchstabenabstand und Erstzeileneinzug (em). */
        const val SPACING_MIN = -0.1f
        const val SPACING_MAX = 1.0f
        const val SPACING_STEP = 0.05f

        /**
         * Preset → Ränder als **Prozent des Viewports** (top/bottom relativ zur Höhe,
         * left/right relativ zur Breite). Die Engine löst sie per [MarginPercents.toPx]
         * auf die crengine-erlaubte px-Liste auf — dadurch skaliert der Rand mit dem Screen.
         */
        fun marginPercentFor(preset: String): MarginPercents = when (preset) {
            MARGIN_NARROW -> MarginPercents(2, 2, 2, 2)
            MARGIN_SNUG -> MarginPercents(3, 3, 3, 3)
            MARGIN_RELAXED -> MarginPercents(6, 6, 7, 7)
            MARGIN_WIDE -> MarginPercents(8, 8, 9, 9)
            MARGIN_XWIDE -> MarginPercents(12, 12, 14, 14)
            else -> MarginPercents.NORMAL
        }

        /** Inverse Abbildung für den Slider (jeder Schritt hat eigene Prozentwerte). */
        fun presetForMarginPercent(mp: MarginPercents): String =
            MARGIN_STEPS.firstOrNull { marginPercentFor(it) == mp } ?: MARGIN_NORMAL
    }
}
