package com.inkleaf.domain.render

/**
 * A bundled reading font as an engine-neutral description. Single source of
 * truth for the UI (selection list + display name) **and** for the engine binding
 * (which asset file gets registered, under which family name it is selectable).
 *
 * Important: [family] is the **registered FreeType family name** of the TTF (e.g.
 * `"DejaVu Sans"` with a space, not `"DejaVuSans"`). Exactly this string is
 * persisted in the settings and passed to crengine-ng as `font.face.default`;
 * crengine-ng picks the font by exact family-name match. [label] is the
 * (verbatim displayable) name in the selection, [asset] the path in the `assets/` tree.
 */
data class NovelFont(
    val family: String,
    val label: String,
    val asset: String,
)

/**
 * Registry of the bundled reading fonts (OFL/permissive, all German-capable). Order
 * = order in the selection. The first entry is the default ([DEFAULT]).
 *
 * - **DejaVu Sans** (Sans, Bitstream-Vera/Public-Domain) — highly readable grotesque.
 * - **Literata** (Serif, OFL-1.1) — old-style serif designed for long-form reading.
 * - **Bitter** (Slab-Serif, OFL-1.1) — strong slab serifs, E-Ink friendly.
 *
 * Provenance/licenses: `render-crengine/native/PROVENANCE.md`, `NOTICE`.
 */
object NovelFonts {
    val ALL: List<NovelFont> = listOf(
        NovelFont(family = "DejaVu Sans", label = "DejaVu Sans", asset = "fonts/DejaVuSans.ttf"),
        NovelFont(family = "Literata", label = "Literata", asset = "fonts/Literata.ttf"),
        NovelFont(family = "Bitter", label = "Bitter", asset = "fonts/Bitter.ttf"),
    )

    /** Default font family (registered family name of the first font). */
    val DEFAULT: String = ALL.first().family

    /** Returns the [NovelFont] for the registered family name or the default font. */
    fun byFamily(family: String): NovelFont =
        ALL.firstOrNull { it.family == family } ?: ALL.first()
}
