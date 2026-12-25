package com.inkleaf.render.crengine

import com.inkleaf.domain.render.Hyphenation
import com.inkleaf.domain.render.ReflowConfig
import com.inkleaf.domain.render.TextAlign

/**
 * Translates an engine-neutral [ReflowConfig] into the crengine-ng layout.
 *
 * Two outputs, because crengine-ng knows two mechanisms:
 *  - [toProperties]: the engine properties set via `propsApply`. The
 *    keys are the real `PROP_*` constants from
 *    `crengine-ng/include/lvdocviewprops.h` — not invented.
 *  - [toUserCss]: text-align is not a property in crengine-ng but a
 *    CSS style (default stylesheet: `body { text-align: justify }`). A
 *    deviating alignment is therefore set as a user-stylesheet snippet.
 *
 * Pure functions without side effects: trivially unit-testable (TDD).
 */
object ReflowCss {

    // PROP_* constants from crengine-ng/include/lvdocviewprops.h:
    private const val PROP_INTERLINE_SPACE = "crengine.interline.space"
    private const val PROP_PAGE_MARGIN_TOP = "crengine.page.margin.top"
    private const val PROP_PAGE_MARGIN_BOTTOM = "crengine.page.margin.bottom"
    private const val PROP_PAGE_MARGIN_LEFT = "crengine.page.margin.left"
    private const val PROP_PAGE_MARGIN_RIGHT = "crengine.page.margin.right"
    private const val PROP_FONT_FACE = "font.face.default"
    // Base weight of all glyphs (lvdocviewprops.h:36, replaces the old
    // PROP_FONT_WEIGHT_EMBOLDEN). 400 = normal, higher = synthetically bolder — on E-Ink
    // well readable. Controlled via the reader typography ([ReflowConfig.fontWeight]).
    private const val PROP_FONT_BASE_WEIGHT = "font.face.base.weight"
    // PROP_HYPHENATION_DICT (lvdocviewprops.h:82). Despite the name "directory", this is
    // the property that SELECTS the ACTIVE hyphenation dictionary: lvdocview.cpp passes its
    // value to HyphDictionaryList::activate(id) — the id is "@none", "@algorithm" or the
    // file name of the registered `.pattern` (crhyphman.cpp registers each dictionary
    // under id = file name). There is NO separate "crengine.hyphenation.dict" property.
    private const val PROP_HYPHENATION_DICT = "crengine.hyphenation.directory"
    private const val PROP_TEXTLANG_MAIN_LANG = "crengine.textlang.main.lang"
    private const val PROP_TEXTLANG_HYPHENATION_ENABLED = "crengine.textlang.hyphenation.enabled"

    // Dictionary IDs from crengine-ng/include/crhyphman.h:
    private const val HYPH_DICT_ID_NONE = "@none"
    private const val HYPH_DICT_ID_ALGORITHM = "@algorithm"

    /**
     * Real TeX pattern dictionaries (crengine-ng `share/crengine-ng/hyph/`,
     * bundled as app assets). The dictionary ID is the file name of the
     * `.pattern` file — crengine-ng activates it via the dictionary list
     * that [CrengineNative.nativeInit] loads from the extracted pattern directory.
     *
     * Only languages with a bundled pattern dictionary; all others fall back to
     * [HYPH_DICT_ID_ALGORITHM] (generic, rule-based hyphenation).
     *
     * Keys are the BCP-47 base codes from [com.inkleaf.domain.render.HyphenationLanguages.SUPPORTED];
     * values are the bundled `.pattern` asset filenames under `hyph/`. A parity test
     * ([HyphenationParityTest]) guards that both lists stay in sync.
     */
    internal val PATTERN_DICTS: Map<String, String> = mapOf(
        "ar" to "hyph-ar.pattern",
        "bg" to "hyph-bg.pattern",
        "bn" to "hyph-bn.pattern",
        "cs" to "hyph-cs.pattern",
        "da" to "hyph-da.pattern",
        "de" to "hyph-de-1996.pattern",
        "el" to "hyph-el-monoton.pattern",
        "en" to "hyph-en-us.pattern",
        "es" to "hyph-es.pattern",
        "fa" to "hyph-fa.pattern",
        "fi" to "hyph-fi.pattern",
        "fr" to "hyph-fr.pattern",
        "gu" to "hyph-gu.pattern",
        "hu" to "hyph-hu.pattern",
        "it" to "hyph-it.pattern",
        "mr" to "hyph-mr.pattern",
        "nl" to "hyph-nl.pattern",
        "pa" to "hyph-pa.pattern",
        "pl" to "hyph-pl.pattern",
        "pt" to "hyph-pt.pattern",
        "ru" to "hyph-ru-ru.pattern",
        "ta" to "hyph-ta.pattern",
        "te" to "hyph-te.pattern",
        "uk" to "hyph-uk.pattern",
    )

    /**
     * Engine properties for [cfg]. [ReflowConfig.fontSizeEm] is deliberately not
     * included — the font size in pixels is computed at apply time from the em size
     * and the viewport geometry and set via `setFontSize`, not via a property.
     */
    fun toProperties(cfg: ReflowConfig): Map<String, String> {
        val props = LinkedHashMap<String, String>()
        props[PROP_INTERLINE_SPACE] = interlineSpacePercent(cfg.lineHeight).toString()
        props[PROP_PAGE_MARGIN_TOP] = cfg.margin.top.toString()
        props[PROP_PAGE_MARGIN_BOTTOM] = cfg.margin.bottom.toString()
        props[PROP_PAGE_MARGIN_LEFT] = cfg.margin.left.toString()
        props[PROP_PAGE_MARGIN_RIGHT] = cfg.margin.right.toString()
        props[PROP_FONT_FACE] = cfg.fontFamily
        props[PROP_FONT_BASE_WEIGHT] = cfg.fontWeight.toString()
        applyHyphenation(props, cfg.hyphenation)
        return props
    }

    /**
     * User stylesheet for the styles that cannot be mapped as a property in
     * crengine-ng (currently only text-align). Set in addition to the default
     * stylesheet via `setStyleSheet`.
     */
    fun toUserCss(cfg: ReflowConfig): String {
        val align = when (cfg.textAlign) {
            TextAlign.JUSTIFY -> "justify"
            TextAlign.LEFT -> "left"
        }
        // Chapters start at the top of a new page (the previous one simply runs out). crengine
        // wraps every EPUB file (spine item — usually exactly one chapter) in an internal
        // `DocFragment` element; a page-break before it therefore applies **markup-independently** at
        // the chapter boundaries — unlike an h1/h2/h3 selector, which does not fit many books
        // (the title is not an h-tag). Proven approach (KOReader "render chapters on new page").
        val chapterBreaks = "DocFragment { page-break-before: always; }\n"
        return "body { text-align: $align }\n$chapterBreaks"
    }

    private fun interlineSpacePercent(lineHeight: Float): Int =
        Math.round(lineHeight * 100)

    private fun applyHyphenation(props: MutableMap<String, String>, hyphenation: Hyphenation) {
        when (hyphenation) {
            is Hyphenation.Off -> {
                props[PROP_HYPHENATION_DICT] = HYPH_DICT_ID_NONE
                props[PROP_TEXTLANG_HYPHENATION_ENABLED] = "0"
            }
            is Hyphenation.Language -> {
                // For DE/EN activate the real TeX pattern dictionary; otherwise
                // it stays with the generic algorithmic hyphenation.
                props[PROP_HYPHENATION_DICT] =
                    PATTERN_DICTS[hyphenation.lang] ?: HYPH_DICT_ID_ALGORITHM
                props[PROP_TEXTLANG_MAIN_LANG] = hyphenation.lang
                props[PROP_TEXTLANG_HYPHENATION_ENABLED] = "1"
            }
        }
    }
}
