package com.komgareader.render.crengine

import com.komgareader.domain.render.Hyphenation
import com.komgareader.domain.render.MarginPercents
import com.komgareader.domain.render.ReflowConfig
import com.komgareader.domain.render.TextAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pure-Kotlin Mapping ReflowConfig -> crengine-ng-Property-Keys. Die hier
 * geprüften Schlüssel sind die echten PROP_*-Konstanten aus
 * crengine-ng/include/lvdocviewprops.h (nicht erfunden):
 *   crengine.interline.space, crengine.page.margin.*, font.face.default,
 *   crengine.hyphenation.directory, crengine.textlang.*.
 *
 * Hinweis zur Trennung: PROP_HYPHENATION_DICT IST "crengine.hyphenation.directory"
 * (lvdocviewprops.h:82) — trotz des Namens der Property, die das aktive Wörterbuch
 * WÄHLT (ihr Wert geht an HyphDictionaryList::activate(id)). Eine separate
 * "crengine.hyphenation.dict"-Property existiert in crengine-ng nicht.
 */
class ReflowCssTest {

    @Test
    fun lineHeight_wird_als_interline_space_prozent_abgebildet() {
        val props = ReflowCss.toProperties(ReflowConfig(lineHeight = 1.0f))
        assertEquals("100", props["crengine.interline.space"])
    }

    @Test
    fun lineHeight_eineinhalb_ergibt_150_prozent() {
        val props = ReflowCss.toProperties(ReflowConfig(lineHeight = 1.5f))
        assertEquals("150", props["crengine.interline.space"])
    }

    @Test
    fun margins_werden_als_viewport_prozent_in_px_auf_die_vier_seiten_props_abgebildet() {
        // 10% von 1200 (Höhe) = 120 → snap auf erlaubtes 130; 10% von 800 (Breite) = 80 → 80.
        // (125 und 75 sind NICHT in der Engine-limitValueList — die Engine würde sie auf 8 resetten.)
        val props = ReflowCss.toProperties(
            ReflowConfig(marginPercent = MarginPercents(top = 10, bottom = 10, left = 10, right = 10)),
            viewportWidth = 800,
            viewportHeight = 1200,
        )
        assertEquals("130", props["crengine.page.margin.top"])
        assertEquals("130", props["crengine.page.margin.bottom"])
        assertEquals("80", props["crengine.page.margin.left"])
        assertEquals("80", props["crengine.page.margin.right"])
    }

    @Test
    fun margins_default_sind_prozentual_und_skalieren_mit_dem_viewport() {
        val small = ReflowCss.toProperties(ReflowConfig(), viewportWidth = 600, viewportHeight = 800)
        val large = ReflowCss.toProperties(ReflowConfig(), viewportWidth = 1600, viewportHeight = 2200)
        // NORMAL = 4% Höhe / 5% Breite: 800*4%=32→30, 2200*4%=88→80; 600*5%=30, 1600*5%=80→80
        assertEquals("30", small["crengine.page.margin.top"])
        assertEquals("80", large["crengine.page.margin.top"])
        assertEquals("30", small["crengine.page.margin.left"])
        assertEquals("80", large["crengine.page.margin.left"])
    }

    @Test
    fun word_letter_und_indent_als_user_css() {
        val css = ReflowCss.toUserCss(
            ReflowConfig(wordSpacingEm = 0.2f, letterSpacingEm = 0.05f, paragraphIndentEm = 1.5f),
        )
        assertTrue(css.contains("word-spacing: 0.2em"), "war: $css")
        assertTrue(css.contains("letter-spacing: 0.05em"), "war: $css")
        assertTrue(css.contains("text-indent: 1.5em"), "war: $css")
    }

    @Test
    fun spacing_werte_werden_mit_punkt_dezimal_und_ohne_float_drift_emittiert() {
        // 7x +0.05f in float32 = 0.35000002f — das darf nicht 1:1 ins CSS landen.
        val css = ReflowCss.toUserCss(ReflowConfig(wordSpacingEm = 0.35000002f))
        assertTrue(css.contains("word-spacing: 0.35em;"), "war: $css")
        assertFalse(css.contains("0.35000002"), "war: $css")
    }

    @Test
    fun default_emitert_kein_spacing_keinen_indent_und_kein_widow_orphan() {
        val css = ReflowCss.toUserCss(ReflowConfig())
        assertFalse(css.contains("word-spacing"), "war: $css")
        assertFalse(css.contains("letter-spacing"), "war: $css")
        assertFalse(css.contains("text-indent"), "war: $css")
        // Kein hartkodiertes widows/orphans: CSS-Default ist 2, Autoren-Styles des Buchs
        // dürfen nicht im Cascade überschrieben werden.
        assertFalse(css.contains("widows"), "war: $css")
        assertFalse(css.contains("orphans"), "war: $css")
    }

    @Test
    fun paragraph_indent_minus_eins_ist_explizit_aus() {
        // -1 = explizit aus (siehe ReflowConfig.paragraphIndentEm): Buch-Einzug aktiv mit 0 überschreiben.
        val css = ReflowCss.toUserCss(ReflowConfig(paragraphIndentEm = -1f))
        assertTrue(css.contains("text-indent: 0em"), "war: $css")
    }

    @Test
    fun negativer_paragraph_indent_wird_als_hanging_indent_emittiert() {
        val css = ReflowCss.toUserCss(ReflowConfig(paragraphIndentEm = -0.1f))
        assertTrue(css.contains("text-indent: -0.1em"), "war: $css")
    }

    @Test
    fun fontFamily_wird_zur_default_font_face() {
        val props = ReflowCss.toProperties(ReflowConfig(fontFamily = "DejaVu Sans"))
        assertEquals("DejaVu Sans", props["font.face.default"])
    }

    @Test
    fun hyphenation_off_setzt_dictionary_auf_none() {
        val props = ReflowCss.toProperties(ReflowConfig(hyphenation = Hyphenation.Off))
        assertEquals("@none", props["crengine.hyphenation.directory"])
    }

    @Test
    fun hyphenation_de_aktiviert_das_echte_deutsche_pattern_woerterbuch() {
        // Deutsch -> echtes TeX-Muster-Wörterbuch (hyph-de-1996.pattern), nicht @algorithm.
        val props = ReflowCss.toProperties(
            ReflowConfig(hyphenation = Hyphenation.Language("de")),
        )
        assertEquals("hyph-de-1996.pattern", props["crengine.hyphenation.directory"])
        assertEquals("de", props["crengine.textlang.main.lang"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun hyphenation_en_aktiviert_das_echte_englische_pattern_woerterbuch() {
        // Englisch -> echtes TeX-Muster-Wörterbuch (hyph-en-us.pattern), nicht @algorithm.
        val props = ReflowCss.toProperties(
            ReflowConfig(hyphenation = Hyphenation.Language("en")),
        )
        assertEquals("hyph-en-us.pattern", props["crengine.hyphenation.directory"])
        assertEquals("en", props["crengine.textlang.main.lang"])
        assertEquals("1", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun hyphenation_unbekannte_sprache_faellt_auf_algorithmische_trennung_zurueck() {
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
    fun hyphenation_off_aktiviert_keine_sprachtrennung() {
        val props = ReflowCss.toProperties(ReflowConfig(hyphenation = Hyphenation.Off))
        assertEquals("0", props["crengine.textlang.hyphenation.enabled"])
    }

    @Test
    fun textAlign_ist_keine_property_sondern_css() {
        // text-align ist in crengine-ng CSS-gesteuert, keine PROP_-Konstante.
        val props = ReflowCss.toProperties(ReflowConfig(textAlign = TextAlign.LEFT))
        assertFalse(props.keys.any { it.contains("align") })
    }

    @Test
    fun textAlign_justify_ergibt_justify_css_auf_body() {
        val css = ReflowCss.toUserCss(ReflowConfig(textAlign = TextAlign.JUSTIFY))
        assertTrue(css.contains("text-align: justify"), "war: $css")
    }

    @Test
    fun textAlign_left_ergibt_left_css_auf_body() {
        val css = ReflowCss.toUserCss(ReflowConfig(textAlign = TextAlign.LEFT))
        assertTrue(css.contains("text-align: left"), "war: $css")
    }

    @Test
    fun fontWeight_wird_auf_die_font_base_weight_property_abgebildet() {
        val props = ReflowCss.toProperties(ReflowConfig(fontWeight = 600))
        assertEquals("600", props["font.face.base.weight"])
    }

    @Test
    fun fontWeight_normal_400_ist_die_default_basisstaerke() {
        val props = ReflowCss.toProperties(ReflowConfig(fontWeight = 400))
        assertEquals("400", props["font.face.base.weight"])
    }

    @Test
    fun kapitel_beginnen_per_docfragment_pagebreak_auf_neuer_seite() {
        // Kapitel sollen oben auf einer neuen Seite starten. crengine bricht zuverlässig am
        // EPUB-Datei-Anfang (DocFragment) um — markup-unabhängig, anders als ein h-Tag-Selektor.
        val css = ReflowCss.toUserCss(ReflowConfig())
        assertTrue(css.contains("DocFragment"), "DocFragment-Selektor fehlt: $css")
        assertTrue(css.contains("page-break-before: always"), "war: $css")
    }
}
