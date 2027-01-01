package com.inkleaf.render.crengine

import com.inkleaf.domain.render.Hyphenation
import com.inkleaf.domain.render.Margins
import com.inkleaf.domain.render.ReflowConfig
import com.inkleaf.domain.render.TextAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pure-Kotlin mapping ReflowConfig -> crengine-ng property keys. The keys checked here
 * are the real PROP_* constants from crengine-ng/include/lvdocviewprops.h (not invented):
 *   crengine.interline.space, crengine.page.margin.*, font.face.default,
 *   crengine.hyphenation.directory, crengine.textlang.*.
 *
 * Note on hyphenation: PROP_HYPHENATION_DICT IS "crengine.hyphenation.directory"
 * (lvdocviewprops.h:82) -- despite the property name, this is the one that SELECTS the
 * active dictionary (its value goes to HyphDictionaryList::activate(id)). A separate
 * "crengine.hyphenation.dict" property does not exist in crengine-ng.
 */
class ReflowCssTest {

    @Test
    fun `lineHeight maps to interline space percent`() {
        val props = ReflowCss.toProperties(ReflowConfig(lineHeight = 1.0f))
        assertEquals("100", props["crengine.interline.space"])
    }

    @Test
    fun `lineHeight 1_5 maps to 150 percent`() {
        val props = ReflowCss.toProperties(ReflowConfig(lineHeight = 1.5f))
        assertEquals("150", props["crengine.interline.space"])
    }

    @Test
    fun `margins map to the four page margin props in px`() {
        val props = ReflowCss.toProperties(
            ReflowConfig(margin = Margins(top = 10, bottom = 20, left = 30, right = 40)),
        )
        assertEquals("10", props["crengine.page.margin.top"])
        assertEquals("20", props["crengine.page.margin.bottom"])
        assertEquals("30", props["crengine.page.margin.left"])
        assertEquals("40", props["crengine.page.margin.right"])
    }

    @Test
    fun `fontFamily maps to the default font face`() {
        val props = ReflowCss.toProperties(ReflowConfig(fontFamily = "DejaVu Sans"))
        assertEquals("DejaVu Sans", props["font.face.default"])
    }

    @Test
    fun `hyphenation off sets dictionary to none`() {
        val props = ReflowCss.toProperties(ReflowConfig(hyphenation = Hyphenation.Off))
        assertEquals("@none", props["crengine.hyphenation.directory"])
    }

    @Test
    fun `hyphenation de activates the real german pattern dictionary`() {
        // German -> real TeX pattern dictionary (hyph-de-1996.pattern), not @algorithm.
        val props = ReflowCss.toProperties(
            ReflowConfig(hyphenation = Hyphenation.Language("de")),
        )
        assertEquals("hyph-de-1996.pattern", props["crengine.hyphenation.directory"])
        assertEquals("de", props["crengine.textlang.main.lang"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun `hyphenation en activates the real english pattern dictionary`() {
        // English -> real TeX pattern dictionary (hyph-en-us.pattern), not @algorithm.
        val props = ReflowCss.toProperties(
            ReflowConfig(hyphenation = Hyphenation.Language("en")),
        )
        assertEquals("hyph-en-us.pattern", props["crengine.hyphenation.directory"])
        assertEquals("en", props["crengine.textlang.main.lang"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun `hyphenation of an unknown language falls back to algorithmic hyphenation`() {
        // For languages without a bundled pattern dictionary the generic @algorithm
        // fallback is used (real hyphenation, lower quality). Use "ja" -- a language
        // not in HyphenationLanguages.SUPPORTED and therefore not in PATTERN_DICTS.
        val props = ReflowCss.toProperties(
            ReflowConfig(hyphenation = Hyphenation.Language("ja")),
        )
        assertEquals("@algorithm", props["crengine.hyphenation.directory"])
        assertEquals("ja", props["crengine.textlang.main.lang"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun `hyphenation off disables language hyphenation`() {
        val props = ReflowCss.toProperties(ReflowConfig(hyphenation = Hyphenation.Off))
        assertEquals("0", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun `textAlign is not a property but css`() {
        // text-align is CSS-controlled in crengine-ng, not a PROP_ constant.
        val props = ReflowCss.toProperties(ReflowConfig(textAlign = TextAlign.LEFT))
        assertFalse(props.keys.any { it.contains("align") })
    }

    @Test
    fun `textAlign justify yields justify css on body`() {
        val css = ReflowCss.toUserCss(ReflowConfig(textAlign = TextAlign.JUSTIFY))
        assertTrue(css.contains("text-align: justify"), "was: $css")
    }

    @Test
    fun `textAlign left yields left css on body`() {
        val css = ReflowCss.toUserCss(ReflowConfig(textAlign = TextAlign.LEFT))
        assertTrue(css.contains("text-align: left"), "was: $css")
    }

    @Test
    fun `fontWeight maps to the font base weight property`() {
        val props = ReflowCss.toProperties(ReflowConfig(fontWeight = 600))
        assertEquals("600", props["font.face.base.weight"])
    }

    @Test
    fun `fontWeight normal 400 is the default base weight`() {
        val props = ReflowCss.toProperties(ReflowConfig(fontWeight = 400))
        assertEquals("400", props["font.face.base.weight"])
    }

    @Test
    fun `chapters start on a new page via DocFragment page-break`() {
        // Chapters should start at the top of a new page. crengine reliably breaks at the
        // start of each EPUB file (DocFragment) -- markup-independent, unlike an h-tag selector.
        val css = ReflowCss.toUserCss(ReflowConfig())
        assertTrue(css.contains("DocFragment"), "DocFragment selector missing: $css")
        assertTrue(css.contains("page-break-before: always"), "was: $css")
    }

    @Test
    fun `engine status line is always off`() {
        // The crengine-drawn page header (book title / clock / page number inside the page
        // bitmap) must never render: the reading view is book text only.
        assertEquals("0", ReflowCss.toProperties(ReflowConfig())["window.status.line"])
    }
}
