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
    fun `dark mode sets dark colors as body css`() {
        val css = ReflowCss.toUserCss(ReflowConfig(darkMode = true))
        assertTrue(css.contains("background-color: #121212 !important"), "was: $css")
        assertTrue(css.contains("color: #E8E8E8 !important"), "was: $css")
    }

    @Test
    fun `light mode sets light colors as body css`() {
        val css = ReflowCss.toUserCss(ReflowConfig(darkMode = false))
        assertTrue(css.contains("background-color: #FFFFFF !important"), "was: $css")
        assertTrue(css.contains("color: #000000 !important"), "was: $css")
    }

    @Test
    fun `colors also apply to html and text containers`() {
        // Publisher CSS on the root (`html { background-color: #fff }`) must not keep the
        // canvas white; element rules like `p { color: #222 }` must not render dark-on-dark.
        // `!important` also beats higher-specificity publisher selectors (`.content p`,
        // `#main a`) and even a publisher `!important` in crengine-ng.
        val css = ReflowCss.toUserCss(ReflowConfig(darkMode = true))
        assertTrue(css.contains("html, body { background-color: #121212 !important; }"), "was: $css")
        assertTrue(
            css.contains("body, p, div, span, li, a, h1, h2, h3, h4, h5, h6, blockquote, td, th { color: #E8E8E8 !important; }"),
            "was: $css",
        )
    }

    @Test
    fun `overrideStyles off omits typography css but keeps colors and chapter breaks`() {
        val css = ReflowCss.toUserCss(ReflowConfig(textAlign = TextAlign.LEFT, overrideStyles = false, darkMode = true))
        assertFalse(css.contains("text-align"), "was: $css")
        assertTrue(css.contains("background-color: #121212 !important"), "was: $css")
        assertTrue(css.contains("DocFragment"), "was: $css")
    }

    @Test
    fun `overrideStyles off suppresses the typography properties`() {
        // "Override publisher layout" off: font face, base weight, line spacing and page
        // margins must not be overwritten via engine properties.
        val props = ReflowCss.toProperties(ReflowConfig(overrideStyles = false))
        assertFalse(props.containsKey("font.face.default"), "was: $props")
        assertFalse(props.containsKey("font.face.base.weight"), "was: $props")
        assertFalse(props.containsKey("crengine.interline.space"), "was: $props")
        assertFalse(props.keys.any { it.startsWith("crengine.page.margin.") }, "was: $props")
    }

    @Test
    fun `overrideStyles off leaves hyphenation untouched`() {
        // Hyphenation is a language setting, not publisher layout.
        val props = ReflowCss.toProperties(
            ReflowConfig(overrideStyles = false, hyphenation = Hyphenation.Language("de")),
        )
        assertEquals("hyph-de-1996.pattern", props["crengine.hyphenation.directory"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun `engine status line is always off`() {
        // The crengine-drawn page header (book title / clock / page number inside the page
        // bitmap) must never render: the reading view is book text only. Set regardless of
        // overrideStyles — it is not publisher layout.
        assertEquals("0", ReflowCss.toProperties(ReflowConfig())["window.status.line"])
        assertEquals(
            "0",
            ReflowCss.toProperties(ReflowConfig(overrideStyles = false))["window.status.line"],
        )
    }

    @Test
    fun `draw buffer clear color matches the page background in both modes`() {
        // crengine clears the draw buffer with background.color.default before painting;
        // it must equal the page CSS background or the buffer rim shows as a frame.
        assertEquals("#FFFFFF", ReflowCss.toProperties(ReflowConfig(darkMode = false))["background.color.default"])
        assertEquals("#121212", ReflowCss.toProperties(ReflowConfig(darkMode = true))["background.color.default"])
        // Also set with overrideStyles off — colors are not publisher layout.
        assertEquals(
            "#121212",
            ReflowCss.toProperties(ReflowConfig(darkMode = true, overrideStyles = false))["background.color.default"],
        )
    }

    @Test
    fun `overrideStyles on sets all typography properties`() {
        val props = ReflowCss.toProperties(
            ReflowConfig(
                overrideStyles = true,
                lineHeight = 1.5f,
                margin = Margins(top = 10, bottom = 20, left = 30, right = 40),
                fontFamily = "Literata",
                fontWeight = 700,
            ),
        )
        assertEquals("150", props["crengine.interline.space"])
        assertEquals("10", props["crengine.page.margin.top"])
        assertEquals("20", props["crengine.page.margin.bottom"])
        assertEquals("30", props["crengine.page.margin.left"])
        assertEquals("40", props["crengine.page.margin.right"])
        assertEquals("Literata", props["font.face.default"])
        assertEquals("700", props["font.face.base.weight"])
    }
}
