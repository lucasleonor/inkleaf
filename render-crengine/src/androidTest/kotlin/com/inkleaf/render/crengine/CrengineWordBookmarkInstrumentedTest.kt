package com.inkleaf.render.crengine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inkleaf.domain.render.Hyphenation
import com.inkleaf.domain.render.ReflowConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Proof for the word-bookmark seam (seam B) over crengine-ng:
 *  1. [CrengineDocument.wordAt] returns a non-empty WordHit (xpointer + word + rect)
 *     for a point in the middle of the text body.
 *  2. [CrengineDocument.rectsFor] finds exactly this xpointer on the current
 *     page again (round-trip point -> xpointer -> rect).
 *  3. Coordinate contract: the rect that [CrengineDocument.wordAt] measures when setting
 *     is identical to the one [CrengineDocument.rectsFor] returns when drawing, and
 *     lies inside the viewport. Guards exactly the class of three coordinate-space bugs
 *     that only surfaced on-device ("saved but no/shifted marker").
 *
 * The `cr3bridge` `.so` is arm64-only; the test therefore runs on a real Boox
 * **and** on the `arm_test` AVD (api-30 x86_64 Google APIs with ARM translation loads
 * the arm64 `.so`) — not on pure x86_64.
 *
 * Prerequisite: the bundled reading fonts and the `*.pattern` hyphenation patterns
 * are in the test assets (`fonts/`, `hyph/`), plus `sample.epub`.
 */
@RunWith(AndroidJUnit4::class)
class CrengineWordBookmarkInstrumentedTest {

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
    fun word_at_and_rects_for_do_a_point_xpointer_rect_round_trip() {
        initFontManager()
        openDocument().use { doc ->
            doc.applyLayout(ReflowConfig(hyphenation = Hyphenation.Language("de")))

            // A point in the upper quarter, horizontally centered on page 0 — should lie in
            // the text body of the first page.
            val hit = doc.wordAt(0, viewportW / 2, viewportH / 4)
            assertTrue("wordAt returns a WordHit, was null", hit != null)
            val word = hit!!
            assertTrue(
                "WordHit has an xpointer, was '${word.xpointer}'",
                word.xpointer.isNotBlank(),
            )

            // Round-trip: the found xpointer must yield a rect on page 0.
            val rects = doc.rectsFor(0, listOf(word.xpointer))
            assertTrue(
                "rectsFor contains the xpointer of the hit, present: ${rects.keys}",
                rects.containsKey(word.xpointer),
            )

            // Coordinate contract: the rect measured when setting (wordAt) and the one
            // returned when drawing (rectsFor) must be identical for the SAME xpointer —
            // otherwise the marker draws shifted or not at all (the three device bugs).
            val drawnRect = rects.getValue(word.xpointer)
            assertEquals("wordAt rect == rectsFor rect (no coordinate-space offset)", word.rect, drawnRect)

            // And it lies in the visible viewport (not negative, not beyond the page;
            // not degenerate). A double-counted page offset would be caught here.
            val r = word.rect
            assertTrue(
                "word rect inside the viewport + non-degenerate, was $r",
                r.left in 0..viewportW && r.right in (r.left + 1)..viewportW &&
                    r.top in 0..viewportH && r.bottom in (r.top + 1)..viewportH,
            )
        }
    }
}
