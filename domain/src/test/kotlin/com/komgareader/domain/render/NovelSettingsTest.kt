package com.komgareader.domain.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Reiner Mapper-Test: die persistierten Primitive (Strings/Floats aus den
 * Settings) werden verlustfrei und engine-neutral in eine [ReflowConfig]
 * übersetzt. Getestet: Defaults, jeder Preset/Enum-Zweig und der Off-Fall.
 */
class NovelSettingsTest {

    @Test fun `defaults ergeben die DEFAULT-aequivalente Config`() {
        val cfg = NovelSettings().toReflowConfig()
        assertEquals(1.0f, cfg.fontSizeEm)
        assertEquals(1.0f, cfg.lineHeight)
        assertEquals(MarginPercents.NORMAL, cfg.marginPercent)
        // Default = registrierter Familienname der ersten gebündelten Schrift ("DejaVu Sans").
        assertEquals(NovelFonts.DEFAULT, cfg.fontFamily)
        assertEquals("DejaVu Sans", cfg.fontFamily)
        assertEquals(TextAlign.JUSTIFY, cfg.textAlign)
        assertEquals(Hyphenation.Off, cfg.hyphenation)
    }

    @Test fun `font- und zeilengroesse werden durchgereicht`() {
        val cfg = NovelSettings(fontSizeEm = 1.4f, lineHeight = 1.5f).toReflowConfig()
        assertEquals(1.4f, cfg.fontSizeEm)
        assertEquals(1.5f, cfg.lineHeight)
    }

    @Test fun `margin-preset NARROW ergibt 2-prozentige Raender`() {
        val cfg = NovelSettings(marginPreset = "NARROW").toReflowConfig()
        assertEquals(MarginPercents(2, 2, 2, 2), cfg.marginPercent)
    }

    @Test fun `margin-preset NORMAL ergibt 4-5-prozentige Raender`() {
        val cfg = NovelSettings(marginPreset = "NORMAL").toReflowConfig()
        assertEquals(MarginPercents(4, 4, 5, 5), cfg.marginPercent)
    }

    @Test fun `margin-preset WIDE ergibt 8-9-prozentige Raender`() {
        val cfg = NovelSettings(marginPreset = "WIDE").toReflowConfig()
        assertEquals(MarginPercents(8, 8, 9, 9), cfg.marginPercent)
    }

    @Test fun `margin-preset SNUG ergibt 3-prozentige Raender`() {
        val cfg = NovelSettings(marginPreset = NovelSettings.MARGIN_SNUG).toReflowConfig()
        assertEquals(MarginPercents(3, 3, 3, 3), cfg.marginPercent)
    }

    @Test fun `margin-preset RELAXED ergibt 6-7-prozentige Raender`() {
        val cfg = NovelSettings(marginPreset = NovelSettings.MARGIN_RELAXED).toReflowConfig()
        assertEquals(MarginPercents(6, 6, 7, 7), cfg.marginPercent)
    }

    @Test fun `margin-preset XWIDE ergibt 12-14-prozentige Raender`() {
        // 100 = a clearly "extra wide" margin (60 was device-confirmed listed but only marginally
        // wider than WIDE=50); 100 is a standard crengine-listed value.
        val cfg = NovelSettings(marginPreset = NovelSettings.MARGIN_XWIDE).toReflowConfig()
        assertEquals(MarginPercents(12, 12, 14, 14), cfg.marginPercent)
    }

    @Test fun `unbekanntes margin-preset faellt auf NORMAL zurueck`() {
        val cfg = NovelSettings(marginPreset = "ХYZ").toReflowConfig()
        assertEquals(MarginPercents.NORMAL, cfg.marginPercent)
    }

    @Test fun `MARGIN_STEPS sind aufsteigend nach Rand-Prozent geordnet`() {
        val pct = NovelSettings.MARGIN_STEPS.map { NovelSettings.marginPercentFor(it).left }
        assertEquals(listOf(2, 3, 5, 7, 9, 14), pct)
    }

    @Test fun `jeder MARGIN_STEP mappt auf seinen eigenen Prozent-Wert`() {
        // Every step resolves to a distinct value via its own when-branch (none silently
        // falls through to the NORMAL default), so the list has as many distinct px as entries.
        val pct = NovelSettings.MARGIN_STEPS.map { NovelSettings.marginPercentFor(it).left }
        assertEquals(NovelSettings.MARGIN_STEPS.size, pct.distinct().size)
    }

    @Test fun `landmarks sind eine Teilmenge der MARGIN_STEPS`() {
        assertTrue(NovelSettings.MARGIN_STEPS.containsAll(NovelSettings.MARGIN_LANDMARKS))
    }

    @Test fun `NARROW NORMAL WIDE XWIDE sind die benannten landmarks`() {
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

    @Test fun `presetForMarginPercent ist die verlustfreie Umkehr von marginPercentFor`() {
        // Round-trip: every step's px maps back to exactly that step (the bug was SNUG/RELAXED/XWIDE
        // round-tripping to NORMAL, so the margin slider snapped back instead of holding the pick).
        NovelSettings.MARGIN_STEPS.forEach { step ->
            assertEquals(step, NovelSettings.presetForMarginPercent(NovelSettings.marginPercentFor(step)))
        }
    }

    @Test fun `presetForMarginPercent faellt bei unbekannten Prozenten auf NORMAL zurueck`() {
        assertEquals(NovelSettings.MARGIN_NORMAL, NovelSettings.presetForMarginPercent(MarginPercents(1, 1, 1, 1)))
    }

    @Test fun `textAlign LEFT wird zum LEFT-Enum`() {
        val cfg = NovelSettings(textAlign = "LEFT").toReflowConfig()
        assertEquals(TextAlign.LEFT, cfg.textAlign)
    }

    @Test fun `textAlign JUSTIFY wird zum JUSTIFY-Enum`() {
        val cfg = NovelSettings(textAlign = "JUSTIFY").toReflowConfig()
        assertEquals(TextAlign.JUSTIFY, cfg.textAlign)
    }

    @Test fun `leere Trennsprache ergibt Hyphenation Off`() {
        val cfg = NovelSettings(hyphenationLang = "").toReflowConfig()
        assertEquals(Hyphenation.Off, cfg.hyphenation)
    }

    @Test fun `gesetzte Trennsprache ergibt Hyphenation Language`() {
        val cfg = NovelSettings(hyphenationLang = "de").toReflowConfig()
        assertEquals(Hyphenation.Language("de"), cfg.hyphenation)
    }

    @Test fun `fontFamily wird durchgereicht`() {
        val cfg = NovelSettings(fontFamily = "Literata").toReflowConfig()
        assertEquals("Literata", cfg.fontFamily)
    }
}
