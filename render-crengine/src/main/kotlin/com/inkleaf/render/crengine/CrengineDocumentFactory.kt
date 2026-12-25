package com.inkleaf.render.crengine

import android.content.Context
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.render.ReflowableDocument
import com.inkleaf.domain.render.ReflowableDocumentFactory
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * crengine-ng implementation of [ReflowableDocumentFactory] (seam B). It encapsulates
 * two things the `app` module should not know about:
 *
 *  1. the **process-wide, exactly-once** engine bootstrap (font manager +
 *     hyphenation patterns) via [CrengineNative.nativeInit] — the native font manager is a
 *     C++ process singleton, double initialization would be undefined behavior;
 *  2. opening a [CrengineDocument] from bytes for a viewport geometry.
 *
 * The bootstrap runs on the first [open] and is **exactly once** via
 * [AtomicBoolean.compareAndSet] — even when several threads open concurrently (no check-then-act).
 */
class CrengineDocumentFactory(
    private val context: Context,
) : ReflowableDocumentFactory {

    /** true once the process-wide font-manager bootstrap has run. */
    private val fontManagerReady = AtomicBoolean(false)

    // Plugin font paths registered before the (single) nativeInit boot; flushed in ensureFontManager().
    private val pendingFontPaths = mutableListOf<String>()

    /**
     * Registers a plugin-supplied font file with the crengine font manager.
     *
     * If the engine has not booted yet (no novel opened), the path is buffered in
     * [pendingFontPaths] and passed to the single [CrengineNative.nativeInit] call when the first
     * novel is opened. Once the engine is booted, the font is registered live via
     * [CrengineNative.nativeAddFont].
     *
     * Concurrency note: this method is [Synchronized]; [ensureFontManager] snapshots
     * [pendingFontPaths] inside [synchronized] as well. A path added in the tiny window after
     * the snapshot but before nativeInit completes is benign — it will be picked up by the next
     * [registerFont] call (which sees [fontManagerReady] == true and delegates to nativeAddFont).
     * A second nativeInit must never be called.
     */
    @Synchronized
    override fun registerFont(absolutePath: String): Boolean {
        // Boot not done yet → defer; ensureFontManager() passes these to the single nativeInit.
        if (!fontManagerReady.get()) {
            if (absolutePath !in pendingFontPaths) pendingFontPaths.add(absolutePath)
            return false
        }
        // Already booted → register live; a second nativeInit is forbidden.
        return CrengineNative.nativeAddFont(absolutePath)
    }

    override fun open(
        bytes: ByteArray,
        formatHint: String,
        viewportWidth: Int,
        viewportHeight: Int,
    ): ReflowableDocument {
        ensureFontManager()
        return CrengineDocument(bytes, formatHint, viewportWidth, viewportHeight)
    }

    /**
     * Initialises the crengine font manager exactly once: extracts all bundled novel fonts
     * ([NovelFonts.ALL]) and hyphenation patterns from assets into the cache, then registers
     * them — together with any plugin fonts buffered in [pendingFontPaths] — via the single
     * [CrengineNative.nativeInit] call. [AtomicBoolean.compareAndSet] wins the race atomically;
     * only the first caller invokes nativeInit, all subsequent callers return immediately.
     */
    private fun ensureFontManager() {
        if (!fontManagerReady.compareAndSet(false, true)) return
        val builtinPaths = NovelFonts.ALL.map { extractAsset(it.asset, context.cacheDir).absolutePath }
        val pending = synchronized(this) { pendingFontPaths.toList() }
        val fontPaths = (builtinPaths + pending).toTypedArray()
        val hyphDir = extractHyphenationPatterns()
        CrengineNative.nativeInit(fontPaths, hyphDir)
    }

    /**
     * Extracts the `.pattern` dictionaries into their own cache directory and returns
     * its path **with a trailing '/'** — crengine-ng recognizes a directory
     * (as opposed to an archive) only by the trailing slash.
     */
    private fun extractHyphenationPatterns(): String {
        val hyphDir = File(context.cacheDir, "hyph").apply { mkdirs() }
        for (pattern in HYPH_PATTERNS) {
            extractAsset("hyph/$pattern", hyphDir)
        }
        return hyphDir.absolutePath + "/"
    }

    /** Copies an asset once into [targetDir] (by base name) and returns the file. */
    private fun extractAsset(asset: String, targetDir: File): File {
        val out = File(targetDir, asset.substringAfterLast('/'))
        if (!out.exists()) {
            context.assets.open(asset).use { input ->
                out.outputStream().use { input.copyTo(it) }
            }
        }
        return out
    }

    internal companion object {
        /** Bundled hyphenation pattern files (assets under `hyph/`) — derived from the one map. */
        val HYPH_PATTERNS = ReflowCss.PATTERN_DICTS.values.toList()

        /** Test accessor for the parity guard. */
        fun hyphPatternFiles(): List<String> = HYPH_PATTERNS
    }
}
