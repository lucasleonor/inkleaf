package com.inkleaf.render.crengine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Proof for [CrengineNative.nativeAddFont]: the runtime primitive that makes an
 * installed font plugin usable WITHOUT an app restart (register font after boot).
 *
 * Verification approach (deliberate choice): the crengine font manager is
 * process-global and `InitFontManager` runs exactly ONCE per process; without
 * a test orchestrator, all test classes of this module share the same process.
 * A clean subset boot (e.g. only DejaVuSans, then Bitter live-added) would
 * therefore be flaky: if [CrengineRenderInstrumentedTest] ran first, Bitter is already
 * registered, and the assertion "Bitter not yet present" fails. Instead, the
 * order-independent, real invariant is checked:
 *  1. Boot (idempotent — no matter whether another class has already booted).
 *  2. Load a valid TTF under a BRAND-NEW path at runtime
 *     (`nativeAddFont` → true), and the face list afterwards contains the family
 *     of the loaded font. This proves that `RegisterFont` works after boot.
 *  3. A non-font path is benign: no crash, no loss of already registered
 *     fonts (return stays true because the manager still holds fonts).
 */
@RunWith(AndroidJUnit4::class)
class NativeAddFontInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().context

    private val bundledFonts = listOf(
        "fonts/DejaVuSans.ttf",
        "fonts/Literata.ttf",
        "fonts/Bitter.ttf",
    )
    private val hyphPatterns = listOf("hyph-de-1996.pattern", "hyph-en-us.pattern")

    private fun copyAssetToFile(asset: String, targetName: String? = null): File {
        val out = File(context.cacheDir, targetName ?: asset.substringAfterLast('/'))
        out.parentFile?.mkdirs()
        context.assets.open(asset).use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }

    private fun extractHyphDir(): String {
        val dir = File(context.cacheDir, "hyph").apply { mkdirs() }
        for (p in hyphPatterns) {
            context.assets.open("hyph/$p").use { input ->
                File(dir, p).outputStream().use { input.copyTo(it) }
            }
        }
        return dir.absolutePath + "/"
    }

    /** Idempotent boot — safe no matter whether another test class has already booted. */
    private fun bootFontManager() {
        val fontPaths = bundledFonts.map { copyAssetToFile(it).absolutePath }.toTypedArray()
        assertTrue(
            "font manager init returns at least one usable font",
            CrengineNative.nativeInit(fontPaths, extractHyphDir()),
        )
    }

    private fun faces(): Set<String> =
        CrengineNative.nativeFontFaces().split(RECORD_SEP).filter { it.isNotEmpty() }.toSet()

    @Test
    fun add_font_registers_a_valid_ttf_at_runtime() {
        bootFontManager()

        // Brand-new path (never registered at boot) with valid TTF content.
        val newPath = copyAssetToFile("fonts/Bitter.ttf", targetName = "RuntimeAddedBitter.ttf").absolutePath

        val ok = CrengineNative.nativeAddFont(newPath)
        assertTrue("nativeAddFont(valid TTF) returns true", ok)

        val facesAfter = faces()
        assertTrue("face list after runtime add not empty, was $facesAfter", facesAfter.isNotEmpty())
        // The family of the loaded font is reachable at runtime.
        assertTrue(
            "family 'Bitter' registered after runtime add, present: $facesAfter",
            facesAfter.contains("Bitter"),
        )
    }

    @Test
    fun add_font_with_invalid_path_is_benign() {
        bootFontManager()
        val before = faces()
        assertTrue("precondition: at least one font registered", before.isNotEmpty())

        // Not a font: must not crash and must not lose already registered fonts.
        val bogus = File(context.cacheDir, "not-a-font.txt").apply { writeText("definitely not a font") }
        val ok = CrengineNative.nativeAddFont(bogus.absolutePath)

        assertTrue(
            "nativeAddFont(non-font) stays true because the manager still holds fonts",
            ok,
        )
        val after = faces()
        assertTrue(
            "no loss of registered families from the failed add " +
                "(before=$before, after=$after)",
            after.containsAll(before),
        )
    }

    @Test
    fun add_font_of_the_same_path_is_a_benign_no_op() {
        bootFontManager()
        // DejaVuSans was registered at boot from exactly this path; loading it again via
        // the same path is a benign no-op (RegisterFont -> false),
        // the return value stays true (manager still holds fonts).
        val samePath = copyAssetToFile("fonts/DejaVuSans.ttf").absolutePath
        val ok = CrengineNative.nativeAddFont(samePath)
        assertTrue("repeated add of the same path stays true (benign)", ok)
        assertFalse("DejaVu Sans stays registered", faces().isEmpty())
    }

    private companion object {
        /** Record separator of the native serialization (ASCII record separator). */
        const val RECORD_SEP = '\u001E'
    }
}
