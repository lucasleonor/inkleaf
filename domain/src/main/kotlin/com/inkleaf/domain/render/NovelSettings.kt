package com.inkleaf.domain.render

/**
 * Persisted novel typography as pure primitives (strings/floats), as stored in the
 * app settings. Engine- and UI-neutral; [toReflowConfig] is the pure mapper onto the
 * [ReflowConfig] that the reflow engine (seam B) understands.
 *
 * The defaults match the settings defaults (em 1.0, lineHeight 1.0, margin NORMAL,
 * font = [NovelFonts.DEFAULT] "DejaVu Sans", alignment JUSTIFY, hyphenation off).
 */
data class NovelSettings(
    val fontSizeEm: Float = 1.0f,
    val lineHeight: Float = 1.0f,
    val marginPreset: String = MARGIN_NORMAL,
    val fontFamily: String = NovelFonts.DEFAULT,
    val textAlign: String = "JUSTIFY",
    val hyphenationLang: String = "",
    val fontWeight: Int = FONT_WEIGHT_DEFAULT,
    val darkMode: Boolean = false,
    val overrideStyles: Boolean = true,
) {
    /** Pure mapper: persisted primitives -> [ReflowConfig] (engine-neutral). */

    fun toReflowConfig(): ReflowConfig = ReflowConfig(
        fontSizeEm = fontSizeEm,
        lineHeight = lineHeight,
        margin = marginFor(marginPreset),
        fontFamily = fontFamily,
        textAlign = if (textAlign == "LEFT") TextAlign.LEFT else TextAlign.JUSTIFY,
        hyphenation = hyphenationLang.ifBlank { null }
            ?.let { Hyphenation.Language(it) }
            ?: Hyphenation.Off,
        fontWeight = fontWeight.coerceIn(FONT_WEIGHT_MIN, FONT_WEIGHT_MAX),
        darkMode = darkMode,
        overrideStyles = overrideStyles,
    )

    companion object {
        const val MARGIN_NARROW = "NARROW"
        const val MARGIN_SNUG = "SNUG"
        const val MARGIN_NORMAL = "NORMAL"
        const val MARGIN_RELAXED = "RELAXED"
        const val MARGIN_WIDE = "WIDE"
        const val MARGIN_XWIDE = "XWIDE"

        /**
         * Ordered list of margin preset keys, ascending in page margin. Single source of truth
         * for the margin slider (the slider's position indexes into this list). Every entry maps
         * to a crengine-listed px in [marginFor]; landmarks ([MARGIN_LANDMARKS]) get named ticks.
         */
        val MARGIN_STEPS: List<String> = listOf(
            MARGIN_NARROW, MARGIN_SNUG, MARGIN_NORMAL, MARGIN_RELAXED, MARGIN_WIDE, MARGIN_XWIDE,
        )

        /**
         * The named landmark steps (Narrow / Normal / Wide / Extra-wide) -- a subset of
         * [MARGIN_STEPS] that carry a label on the slider; the in-between steps (Snug, Relaxed)
         * are unlabelled intermediates.
         */
        val MARGIN_LANDMARKS: Set<String> = setOf(
            MARGIN_NARROW, MARGIN_NORMAL, MARGIN_WIDE, MARGIN_XWIDE,
        )

        /** Base font weight (crengine `font.face.base.weight`): 400 = normal, higher = bolder. */
        const val FONT_WEIGHT_DEFAULT = 400
        const val FONT_WEIGHT_MIN = 400
        const val FONT_WEIGHT_MAX = 900
        const val FONT_WEIGHT_STEP = 100

        /** Font size (em): min, max, step -- SSOT for reader panel + settings. */
        const val FONT_SIZE_MIN = 0.7f
        const val FONT_SIZE_MAX = 2.5f
        const val FONT_SIZE_STEP = 0.1f

        /** Line height (em multiplier): min, max, step. */
        const val LINE_HEIGHT_MIN = 0.8f
        const val LINE_HEIGHT_MAX = 2.0f
        const val LINE_HEIGHT_STEP = 0.1f

        /**
         * Preset string -> concrete [Margins]; unknown falls back to NORMAL.
         *
         * The px values must be in the crengine-ng allowlist
         * ({...,12,...,20,25,...,40,50,...}, see `LVDocView::propsUpdateDefaults`):
         * `limitValueList` silently resets a NON-listed value to the default (8),
         * so e.g. 24/48 both collapsed to 8 and the margin slider became ineffective.
         * Confirmed-listed: 12, 20, 25, 40, 50 -> NARROW < SNUG < NORMAL < RELAXED < WIDE.
         *
         * XWIDE = 100: device-confirmed that 60 IS crengine-listed (it rendered wider, not collapsed
         * to 8), but 50->60 was only marginally wider, so XWIDE jumps to 100 for a clearly "extra wide"
         * margin (100 is a standard crengine-listed value). Do NOT invent unlisted intermediates
         * between the confirmed values.
         */
        fun marginFor(preset: String): Margins = when (preset) {
            MARGIN_NARROW -> Margins(12, 12, 12, 12)
            MARGIN_SNUG -> Margins(20, 20, 20, 20)
            MARGIN_RELAXED -> Margins(40, 40, 40, 40)
            MARGIN_WIDE -> Margins(50, 50, 50, 50)
            MARGIN_XWIDE -> Margins(100, 100, 100, 100)
            else -> Margins.NORMAL
        }

        /**
         * Reverse of [marginFor]: the [MARGIN_STEPS] entry whose [marginFor] equals [margins], else
         * [MARGIN_NORMAL]. Each step has a distinct px, so the px->preset round-trip is lossless.
         * A missing case here was the bug where SNUG/RELAXED/XWIDE round-tripped to NORMAL and the
         * margin slider snapped back to Normal instead of holding the picked step.
         */
        fun presetForMargin(margins: Margins): String =
            MARGIN_STEPS.firstOrNull { marginFor(it) == margins } ?: MARGIN_NORMAL
    }
}
