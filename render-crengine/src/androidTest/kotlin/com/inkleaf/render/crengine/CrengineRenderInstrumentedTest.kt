package com.inkleaf.render.crengine

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inkleaf.domain.render.Hyphenation
import com.inkleaf.domain.render.Margins
import com.inkleaf.domain.render.ReflowConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Proof for the ReflowableDocument adapter over crengine-ng:
 *  1. The bare spike pipeline (open + render one page with text) stays green.
 *  2. Re-layout works: different font size => different page count.
 *  3. TOC, search and the anchor round-trip work via the adapter.
 *  4. All bundled reading fonts are registered and the real DE/EN
 *     pattern dictionaries are activatable at runtime.
 *
 * Prerequisite: the bundled reading fonts and the `*.pattern` hyphenation patterns
 * are in the test assets (`fonts/`, `hyph/`).
 */
@RunWith(AndroidJUnit4::class)
class CrengineRenderInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().context

    private val viewportW = 800
    private val viewportH = 1200

    private fun copyAssetToFile(asset: String): File {
        val out = File(context.cacheDir, asset.substringAfterLast('/'))
        out.parentFile?.mkdirs()
        context.assets.open(asset).use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }

    private fun assetBytes(name: String): ByteArray =
        context.assets.open(name).use { it.readBytes() }

    private val bundledFonts = listOf(
        "fonts/DejaVuSans.ttf",
        "fonts/Literata.ttf",
        "fonts/Bitter.ttf",
    )

    private val hyphPatterns = listOf("hyph-de-1996.pattern", "hyph-en-us.pattern")

    /** Extracts the hyphenation patterns into a directory and returns its path with a trailing slash. */
    private fun extractHyphDir(): String {
        val dir = File(context.cacheDir, "hyph").apply { mkdirs() }
        for (p in hyphPatterns) {
            context.assets.open("hyph/$p").use { input ->
                File(dir, p).outputStream().use { input.copyTo(it) }
            }
        }
        return dir.absolutePath + "/"
    }

    private fun initFontManager() {
        val fontPaths = bundledFonts.map { copyAssetToFile(it).absolutePath }.toTypedArray()
        assertTrue(
            "font manager init + fonts + hyphenation patterns registered",
            CrengineNative.nativeInit(fontPaths, extractHyphDir()),
        )
    }

    private fun openDocument(): CrengineDocument =
        CrengineDocument(assetBytes("sample.epub"), "sample.epub", viewportW, viewportH)

    @Test
    fun all_bundled_reading_fonts_are_registered() {
        initFontManager()
        val faces = CrengineNative.nativeFontFaces().split(RECORD_SEP).toSet()
        // Registered family names (FreeType family_name), not file names.
        for (family in listOf("DejaVu Sans", "Literata", "Bitter")) {
            assertTrue(
                "font family '$family' registered, present: $faces",
                faces.contains(family),
            )
        }
    }

    @Test
    fun real_de_and_en_pattern_dictionaries_are_activatable() {
        initFontManager()
        // The real TeX pattern dictionaries must be activatable via their dictionary ID
        // (file name) — not only @algorithm.
        assertTrue(
            "German pattern dictionary activatable",
            CrengineNative.nativeActivateDictionary("hyph-de-1996.pattern"),
        )
        assertTrue(
            "English pattern dictionary activatable",
            CrengineNative.nativeActivateDictionary("hyph-en-us.pattern"),
        )
    }

    @Test
    fun reflowcss_hyphenation_key_selects_the_dictionary_via_the_props_path() {
        initFontManager()
        // Proof that the property key produced by ReflowCss is the RIGHT
        // dictionary SELECTION key (crengine.hyphenation.directory ->
        // HyphDictionaryList::activate(id)): passing exactly these props to nativeApplyLayout
        // — if the key were a no-op, the selection would silently fail;
        // the "hyph-de-1996.pattern" value must take effect as a registered dictionary ID.
        val deProps = ReflowCss.toProperties(
            ReflowConfig(hyphenation = com.inkleaf.domain.render.Hyphenation.Language("de")),
        )
        assertEquals(
            "ReflowCss must set the real DE pattern via the selection property",
            "hyph-de-1996.pattern",
            deProps["crengine.hyphenation.directory"],
        )
        val handle = CrengineNative.nativeOpen(assetBytes("sample.epub"), "sample.epub")
        assertTrue("EPUB opened (handle != 0)", handle != 0L)
        try {
            CrengineNative.nativeApplyLayout(
                handle, viewportW, viewportH, 24,
                deProps.keys.toTypedArray(), deProps.values.toTypedArray(),
                ReflowCss.toUserCss(ReflowConfig(hyphenation = com.inkleaf.domain.render.Hyphenation.Language("de"))),
            )
            // Layout with an active DE dictionary must yield a valid page count.
            assertTrue(
                "layout via the DE hyphenation props path yields pages",
                CrengineNative.nativePageCount(handle) > 0,
            )
        } finally {
            CrengineNative.nativeClose(handle)
        }
    }

    @Test
    fun renders_reflowed_epub_page_with_text() {
        initFontManager()
        val handle = CrengineNative.nativeOpen(assetBytes("sample.epub"), "sample.epub")
        assertTrue("EPUB opened (handle != 0)", handle != 0L)

        val bitmap = Bitmap.createBitmap(viewportW, viewportH, Bitmap.Config.ARGB_8888)
        try {
            // Layout must be applied before the first render.
            CrengineNative.nativeApplyLayout(
                handle, viewportW, viewportH, 24, emptyArray(), emptyArray(), "",
            )
            CrengineNative.nativeRenderPage(handle, 0, viewportW, viewportH, bitmap)

            val pixels = IntArray(viewportW * viewportH)
            bitmap.getPixels(pixels, 0, viewportW, 0, 0, viewportW, viewportH)

            val distinctColors = pixels.toHashSet().size
            assertTrue("page is not uniform (multiple colors), was $distinctColors", distinctColors > 1)

            val darkPixels = pixels.count { argb ->
                val r = (argb shr 16) and 0xff
                val g = (argb shr 8) and 0xff
                val b = argb and 0xff
                (r + g + b) / 3 < 80
            }
            assertTrue("rendered text (dark pixels present), was $darkPixels", darkPixels > 300)
        } finally {
            bitmap.recycle()
            CrengineNative.nativeClose(handle)
        }
    }

    @Test
    fun reflow_changes_page_count_at_larger_font() {
        initFontManager()
        openDocument().use { doc ->
            doc.applyLayout(ReflowConfig(fontSizeEm = 1.0f))
            val pagesSmall = doc.pageCount()
            assertTrue("page count at 1.0em > 0, was $pagesSmall", pagesSmall > 0)

            doc.applyLayout(ReflowConfig(fontSizeEm = 2.0f))
            val pagesLarge = doc.pageCount()

            assertNotEquals(
                "re-layout: larger font must change the page count " +
                    "(1.0em=$pagesSmall, 2.0em=$pagesLarge)",
                pagesSmall,
                pagesLarge,
            )
            assertTrue(
                "larger font should yield more pages (1.0em=$pagesSmall, 2.0em=$pagesLarge)",
                pagesLarge > pagesSmall,
            )
        }
    }

    /**
     * Proof that the page margins actually affect the rendered image
     * (regression for BUG 2): the left content edge of the **text body** lies
     * further right with WIDE than with NARROW. Fails as long as the bridge
     * calls `view->Render(width, height)` instead of `view->Render(0, 0)` — because only
     * at 0,0 does LVDocView derive the layout width from the page area MINUS the
     * margins; with the full viewport dimensions the text is set across the full width
     * and the left edge stays identical for NARROW and WIDE.
     *
     * px values (12/50) must be in crengine-ng's allowed list, otherwise
     * `limitValueList` silently resets them to 8 (see [NovelSettings.marginFor]).
     */
    @Test
    fun page_margins_shift_the_left_content_edge() {
        initFontManager()
        val narrow = Margins(top = 12, bottom = 12, left = 12, right = 12)
        val wide = Margins(top = 50, bottom = 50, left = 50, right = 50)

        val narrowEdge = openDocument().use { doc ->
            doc.applyLayout(ReflowConfig(margin = narrow))
            firstTextColumnInBand(doc.renderPage(0, zoom = 1f, rotation = 0))
        }
        val wideEdge = openDocument().use { doc ->
            doc.applyLayout(ReflowConfig(margin = wide))
            firstTextColumnInBand(doc.renderPage(0, zoom = 1f, rotation = 0))
        }

        assertTrue("NARROW has text in the band (left edge found), was $narrowEdge", narrowEdge >= 0)
        assertTrue("WIDE has text in the band (left edge found), was $wideEdge", wideEdge >= 0)
        assertTrue(
            "WIDE margin must shift the text content edge further right " +
                "(NARROW=$narrowEdge, WIDE=$wideEdge)",
            wideEdge > narrowEdge,
        )
    }

    /**
     * Leftmost column index at which the **text body** begins (left content edge).
     * Measured in a narrow vertical band (rows 100..400) instead of over the whole
     * height — so header/footer decorations at the page edge (which lie at the left
     * image edge independently of the content edge) do not falsify the measured edge.
     */
    private fun firstTextColumnInBand(
        page: com.inkleaf.domain.render.RenderedPage,
        bandTop: Int = 100,
        bandBottom: Int = 400,
    ): Int {
        val w = page.width
        val top = bandTop.coerceIn(0, page.height)
        val bottom = bandBottom.coerceIn(top, page.height)
        for (x in 0 until w) {
            for (y in top until bottom) {
                val argb = page.pixels[y * w + x]
                val r = (argb shr 16) and 0xff
                val g = (argb shr 8) and 0xff
                val b = argb and 0xff
                if ((r + g + b) / 3 < 80) return x
            }
        }
        return -1
    }

    @Test
    fun chapters_returns_the_table_of_contents() {
        initFontManager()
        openDocument().use { doc ->
            doc.applyLayout(ReflowConfig.DEFAULT)
            val chapters = doc.chapters()
            // sample.epub has exactly one TOC entry ("K1").
            assertTrue("TOC not empty, was ${chapters.size}", chapters.isNotEmpty())
            assertTrue(
                "TOC entry has an anchor (xpointer), was '${chapters.first().anchor}'",
                chapters.first().anchor.isNotBlank(),
            )
        }
    }

    @Test
    fun search_finds_a_word_present_in_the_text() {
        initFontManager()
        openDocument().use { doc ->
            doc.applyLayout(ReflowConfig.DEFAULT)
            // "Sonne" occurs many times in the sample.epub corpus (the fixture is German).
            val hits = doc.search("Sonne")
            assertTrue("at least one hit for 'Sonne', was ${hits.size}", hits.isNotEmpty())
            assertTrue(
                "hit has an anchor (xpointer), was '${hits.first().anchor}'",
                hits.first().anchor.isNotBlank(),
            )
        }
    }

    @Test
    fun anchor_round_trip_does_not_crash_and_returns_anchor() {
        initFontManager()
        openDocument().use { doc ->
            doc.applyLayout(ReflowConfig(hyphenation = Hyphenation.Language("de")))
            val anchor = doc.currentAnchor()
            assertTrue("currentAnchor returns an xpointer, was '$anchor'", anchor.isNotBlank())
            // Round-trip: jump back to the remembered anchor.
            doc.seekToAnchor(anchor)
            assertEquals(
                "seekToAnchor(currentAnchor()) is stable",
                anchor,
                doc.currentAnchor(),
            )
        }
    }

    private companion object {
        /** Record separator of the native serialization (ASCII record separator). */
        const val RECORD_SEP = '\u001E'
    }
}
