package com.inkleaf.domain.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pure mapper test: the persisted primitives (strings/floats from the
 * settings) are translated losslessly and engine-neutrally into a [ReflowConfig].
 * Tested: defaults, every preset/enum branch and the off case.
 */
class NovelSettingsTest {

    @Test fun `defaults produce the DEFAULT-equivalent config`() {
        val cfg = NovelSettings().toReflowConfig()
        assertEquals(1.0f, cfg.fontSizeEm)
        assertEquals(1.0f, cfg.lineHeight)
        assertEquals(Margins.NORMAL, cfg.margin)
        // Default = registered family name of the first bundled font ("DejaVu Sans").
        assertEquals(NovelFonts.DEFAULT, cfg.fontFamily)
        assertEquals("DejaVu Sans", cfg.fontFamily)
        assertEquals(TextAlign.JUSTIFY, cfg.textAlign)
        assertEquals(Hyphenation.Off, cfg.hyphenation)
    }

    @Test fun `font size and line height are passed through`() {
        val cfg = NovelSettings(fontSizeEm = 1.4f, lineHeight = 1.5f).toReflowConfig()
        assertEquals(1.4f, cfg.fontSizeEm)
        assertEquals(1.5f, cfg.lineHeight)
    }

    @Test fun `margin preset NARROW yields narrow margins`() {
        val cfg = NovelSettings(marginPreset = "NARROW").toReflowConfig()
        assertEquals(Margins(12, 12, 12, 12), cfg.margin)
    }

    @Test fun `margin preset NORMAL yields normal margins`() {
        val cfg = NovelSettings(marginPreset = "NORMAL").toReflowConfig()
        assertEquals(Margins(25, 25, 25, 25), cfg.margin)
    }

    @Test fun `margin preset WIDE yields wide margins`() {
        val cfg = NovelSettings(marginPreset = "WIDE").toReflowConfig()
        assertEquals(Margins(50, 50, 50, 50), cfg.margin)
    }

    @Test fun `margin preset SNUG yields listed 20px margins`() {
        val cfg = NovelSettings(marginPreset = NovelSettings.MARGIN_SNUG).toReflowConfig()
        assertEquals(Margins(20, 20, 20, 20), cfg.margin)
    }

    @Test fun `margin preset RELAXED yields listed 40px margins`() {
        val cfg = NovelSettings(marginPreset = NovelSettings.MARGIN_RELAXED).toReflowConfig()
        assertEquals(Margins(40, 40, 40, 40), cfg.margin)
    }

    @Test fun `margin preset XWIDE yields 100px margins`() {
        // 100 = a clearly "extra wide" margin (60 was device-confirmed listed but only marginally
        // wider than WIDE=50); 100 is a standard crengine-listed value.
        val cfg = NovelSettings(marginPreset = NovelSettings.MARGIN_XWIDE).toReflowConfig()
        assertEquals(Margins(100, 100, 100, 100), cfg.margin)
    }

    @Test fun `unknown margin preset falls back to NORMAL`() {
        val cfg = NovelSettings(marginPreset = "XYZ").toReflowConfig()
        assertEquals(Margins.NORMAL, cfg.margin)
    }

    @Test fun `MARGIN_STEPS are ordered ascending by margin px`() {
        val px = NovelSettings.MARGIN_STEPS.map { NovelSettings.marginFor(it).left }
        assertEquals(listOf(12, 20, 25, 40, 50, 100), px)
    }

    @Test fun `every MARGIN_STEP maps to its own listed px value`() {
        // Every step resolves to a distinct value via its own when-branch (none silently
        // falls through to the NORMAL default), so the list has as many distinct px as entries.
        val px = NovelSettings.MARGIN_STEPS.map { NovelSettings.marginFor(it).left }
        assertEquals(NovelSettings.MARGIN_STEPS.size, px.distinct().size)
    }

    @Test fun `landmarks are a subset of MARGIN_STEPS`() {
        assertTrue(NovelSettings.MARGIN_STEPS.containsAll(NovelSettings.MARGIN_LANDMARKS))
    }

    @Test fun `NARROW NORMAL WIDE XWIDE are the named landmarks`() {
        assertEquals(
            setOf(
                NovelSettings.MARGIN_NARROW,
                NovelSettings.MARGIN_NORMAL,
                NovelSettings.MARGIN_WIDE,
                NovelSettings.MARGIN_XWIDE,
            ),
            NovelSettings.MARGIN_LANDMARKS,
        )
    }

    @Test fun `presetForMargin is the lossless inverse of marginFor for every step`() {
        // Round-trip: every step's px maps back to exactly that step (the bug was SNUG/RELAXED/XWIDE
        // round-tripping to NORMAL, so the margin slider snapped back instead of holding the pick).
        NovelSettings.MARGIN_STEPS.forEach { step ->
            assertEquals(step, NovelSettings.presetForMargin(NovelSettings.marginFor(step)))
        }
    }

    @Test fun `presetForMargin falls back to NORMAL for unknown px`() {
        assertEquals(NovelSettings.MARGIN_NORMAL, NovelSettings.presetForMargin(Margins(7, 7, 7, 7)))
    }

    @Test fun `textAlign LEFT maps to the LEFT enum`() {
        val cfg = NovelSettings(textAlign = "LEFT").toReflowConfig()
        assertEquals(TextAlign.LEFT, cfg.textAlign)
    }

    @Test fun `textAlign JUSTIFY maps to the JUSTIFY enum`() {
        val cfg = NovelSettings(textAlign = "JUSTIFY").toReflowConfig()
        assertEquals(TextAlign.JUSTIFY, cfg.textAlign)
    }

    @Test fun `empty hyphenation language yields Hyphenation Off`() {
        val cfg = NovelSettings(hyphenationLang = "").toReflowConfig()
        assertEquals(Hyphenation.Off, cfg.hyphenation)
    }

    @Test fun `set hyphenation language yields Hyphenation Language`() {
        val cfg = NovelSettings(hyphenationLang = "de").toReflowConfig()
        assertEquals(Hyphenation.Language("de"), cfg.hyphenation)
    }

    @Test fun `fontFamily is passed through`() {
        val cfg = NovelSettings(fontFamily = "Literata").toReflowConfig()
        assertEquals("Literata", cfg.fontFamily)
    }

    @Test fun `darkMode is passed through`() {
        assertFalse(NovelSettings().toReflowConfig().darkMode)
        assertTrue(NovelSettings(darkMode = true).toReflowConfig().darkMode)
    }

    @Test fun `overrideStyles is passed through`() {
        assertTrue(NovelSettings().toReflowConfig().overrideStyles)
        assertFalse(NovelSettings(overrideStyles = false).toReflowConfig().overrideStyles)
    }
}
