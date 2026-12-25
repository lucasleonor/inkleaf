package com.inkleaf.domain.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Secures the central font registry: the bundled family names are
 * exactly the registered FreeType names (engine picks by exact match),
 * the default is the first font, and [NovelFonts.byFamily] falls back cleanly.
 */
class NovelFontsTest {

    @Test fun `contains the three bundled reading fonts with exact family names`() {
        val families = NovelFonts.ALL.map { it.family }
        assertEquals(listOf("DejaVu Sans", "Literata", "Bitter"), families)
    }

    @Test fun `every entry references a font asset and carries a label`() {
        NovelFonts.ALL.forEach { font ->
            assertTrue(font.asset.startsWith("fonts/"), "Asset-Pfad: ${font.asset}")
            assertTrue(font.asset.endsWith(".ttf"), "TTF erwartet: ${font.asset}")
            assertTrue(font.label.isNotBlank(), "label set for ${font.family}")
        }
    }

    @Test fun `DEFAULT is the first bundled font`() {
        assertEquals("DejaVu Sans", NovelFonts.DEFAULT)
        assertEquals(NovelFonts.ALL.first().family, NovelFonts.DEFAULT)
    }

    @Test fun `byFamily returns the matching entry`() {
        assertEquals("Literata", NovelFonts.byFamily("Literata").family)
    }

    @Test fun `byFamily falls back to the first font for an unknown family`() {
        // e.g. a stale persisted value like "DejaVuSans" (without a space).
        assertEquals(NovelFonts.ALL.first(), NovelFonts.byFamily("DejaVuSans"))
    }
}
