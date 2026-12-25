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
 * Pure-Kotlin mapping ReflowConfig -> crengine-ng property keys. The keys
 * checked here are the real PROP_* constants from
 * crengine-ng/include/lvdocviewprops.h (not invented):
 *   crengine.interline.space, crengine.page.margin.*, font.face.default,
 *   crengine.hyphenation.directory, crengine.textlang.*.
 *
 * Hyphenation note: PROP_HYPHENATION_DICT IS "crengine.hyphenation.directory"
 * (lvdocviewprops.h:82) — despite the name, it is the property that SELECTS the
 * active dictionary (its value goes to HyphDictionaryList::activate(id)). A separate
 * "crengine.hyphenation.dict" property does not exist in crengine-ng.
 */
class ReflowCssTest {

    @Test
    fun lineHeight_is_mapped_to_interline_space_percent() {
        val props = ReflowCss.toProperties(ReflowConfig(lineHeight = 1.0f))
        assertEquals("100", props["crengine.interline.space"])
    }

    @Test
    fun lineHeight_one_and_a_half_yields_150_percent() {
        val props = ReflowCss.toProperties(ReflowConfig(lineHeight = 1.5f))
        assertEquals("150", props["crengine.interline.space"])
    }

    @Test
    fun margins_are_mapped_to_the_four_page_props_in_pixels() {
        val props = ReflowCss.toProperties(
            ReflowConfig(margin = Margins(top = 10, bottom = 20, left = 30, right = 40)),
        )
        assertEquals("10", props["crengine.page.margin.top"])
        assertEquals("20", props["crengine.page.margin.bottom"])
        assertEquals("30", props["crengine.page.margin.left"])
        assertEquals("40", props["crengine.page.margin.right"])
    }

    @Test
    fun fontFamily_becomes_the_default_font_face() {
        val props = ReflowCss.toProperties(ReflowConfig(fontFamily = "DejaVu Sans"))
        assertEquals("DejaVu Sans", props["font.face.default"])
    }

    @Test
    fun hyphenation_off_sets_dictionary_to_none() {
        val props = ReflowCss.toProperties(ReflowConfig(hyphenation = Hyphenation.Off))
        assertEquals("@none", props["crengine.hyphenation.directory"])
    }

    @Test
    fun hyphenation_de_activates_the_real_german_pattern_dictionary() {
        // German -> real TeX pattern dictionary (hyph-de-1996.pattern), not @algorithm.
        val props = ReflowCss.toProperties(
            ReflowConfig(hyphenation = Hyphenation.Language("de")),
        )
        assertEquals("hyph-de-1996.pattern", props["crengine.hyphenation.directory"])
        assertEquals("de", props["crengine.textlang.main.lang"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun hyphenation_en_activates_the_real_english_pattern_dictionary() {
        // English -> real TeX pattern dictionary (hyph-en-us.pattern), not @algorithm.
        val props = ReflowCss.toProperties(
            ReflowConfig(hyphenation = Hyphenation.Language("en")),
        )
        assertEquals("hyph-en-us.pattern", props["crengine.hyphenation.directory"])
        assertEquals("en", props["crengine.textlang.main.lang"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun hyphenation_unknown_language_falls_back_to_algorithmic_hyphenation() {
        // For languages without a bundled pattern dictionary the generic @algorithm
        // fallback is used (real hyphenation, lower quality). Use "ja" — a language
        // not in HyphenationLanguages.SUPPORTED and therefore not in PATTERN_DICTS.
        val props = ReflowCss.toProperties(
            ReflowConfig(hyphenation = Hyphenation.Language("ja")),
        )
        assertEquals("@algorithm", props["crengine.hyphenation.directory"])
        assertEquals("ja", props["crengine.textlang.main.lang"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun hyphenation_off_enables_no_language_hyphenation() {
        val props = ReflowCss.toProperties(ReflowConfig(hyphenation = Hyphenation.Off))
        assertEquals("0", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun textAlign_is_not_a_property_but_css() {
        // text-align is CSS-controlled in crengine-ng, not a PROP_ constant.
        val props = ReflowCss.toProperties(ReflowConfig(textAlign = TextAlign.LEFT))
        assertFalse(props.keys.any { it.contains("align") })
    }

    @Test
    fun textAlign_justify_yields_justify_css_on_body() {
        val css = ReflowCss.toUserCss(ReflowConfig(textAlign = TextAlign.JUSTIFY))
        assertTrue(css.contains("text-align: justify"), "was: $css")
    }

    @Test
    fun textAlign_left_yields_left_css_on_body() {
        val css = ReflowCss.toUserCss(ReflowConfig(textAlign = TextAlign.LEFT))
        assertTrue(css.contains("text-align: left"), "was: $css")
    }

    @Test
    fun fontWeight_is_mapped_to_the_font_base_weight_property() {
        val props = ReflowCss.toProperties(ReflowConfig(fontWeight = 600))
        assertEquals("600", props["font.face.base.weight"])
    }

    @Test
    fun fontWeight_normal_400_is_the_default_base_weight() {
        val props = ReflowCss.toProperties(ReflowConfig(fontWeight = 400))
        assertEquals("400", props["font.face.base.weight"])
    }

    @Test
    fun chapters_start_on_a_new_page_via_docfragment_pagebreak() {
        // Chapters are meant to start at the top of a new page. crengine reliably breaks at
        // the EPUB file start (DocFragment) — markup-independent, unlike an h-tag selector.
        val css = ReflowCss.toUserCss(ReflowConfig())
        assertTrue(css.contains("DocFragment"), "DocFragment selector missing: $css")
        assertTrue(css.contains("page-break-before: always"), "was: $css")
    }
}
