package com.inkleaf.render.crengine

import android.graphics.Bitmap
import com.inkleaf.domain.render.Chapter
import com.inkleaf.domain.render.IntRect
import com.inkleaf.domain.render.PageSize
import com.inkleaf.domain.render.ReflowConfig
import com.inkleaf.domain.render.ReflowableDocument
import com.inkleaf.domain.render.RenderedPage
import com.inkleaf.domain.render.SearchHit
import com.inkleaf.domain.render.WordHit

/**
 * crengine-ng implementation of the reflowable render seam (seam B, EPUB only).
 *
 * Holds a native `LVDocView` handle and the current viewport. Unlike the
 * paginated MuPDF path, the layout (and thus the page count) depends on the
 * viewport and the typography: [applyLayout] re-reflows at the current
 * viewport size. [setViewport] reports a size change and re-reflows with the
 * last applied configuration.
 *
 * Not thread-safe — one instance per reading flow; [close] releases the native
 * handle. Before the first [applyLayout], [CrengineNative.nativeInit]
 * (font manager + at least one registered font) must have run.
 *
 * Serialization format of the native TOC/search results: records separated
 * by 0x1E, fields within a record by 0x1F.
 */
class CrengineDocument(
    bytes: ByteArray,
    formatHint: String,
    viewportWidth: Int,
    viewportHeight: Int,
) : ReflowableDocument {

    private val handle: Long = CrengineNative.nativeOpen(bytes, formatHint)
    private var width: Int = viewportWidth
    private var height: Int = viewportHeight
    private var lastConfig: ReflowConfig = ReflowConfig.DEFAULT

    init {
        require(handle != 0L) { "crengine could not open the document" }
    }

    /** Reports a new viewport size and re-reflows with the last config. */
    fun setViewport(viewportWidth: Int, viewportHeight: Int) {
        width = viewportWidth
        height = viewportHeight
        applyLayout(lastConfig)
    }

    override fun applyLayout(cfg: ReflowConfig) {
        lastConfig = cfg
        val props = ReflowCss.toProperties(cfg)
        val keys = props.keys.toTypedArray()
        val vals = props.values.toTypedArray()
        CrengineNative.nativeApplyLayout(
            handle = handle,
            width = width,
            height = height,
            fontSizePx = fontSizePx(cfg.fontSizeEm),
            keys = keys,
            vals = vals,
            userCss = ReflowCss.toUserCss(cfg),
        )
    }

    override fun pageCount(): Int = CrengineNative.nativePageCount(handle)

    override fun pageSize(index: Int): PageSize = PageSize(width, height)

    /**
     * Renders the re-flowed page [index] into the viewport. [zoom] and
     * [rotation] are ignored in reflow mode: the font size controls the
     * "magnification", the geometry is fixed by the viewport.
     */
    override fun renderPage(index: Int, zoom: Float, rotation: Int): RenderedPage {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            CrengineNative.nativeRenderPage(handle, index, width, height, bitmap)
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            return RenderedPage(width = width, height = height, pixels = pixels)
        } finally {
            bitmap.recycle()
        }
    }

    override fun chapters(): List<Chapter> =
        parseRecords(CrengineNative.nativeChapters(handle)) { fields ->
            Chapter(
                title = fields.getOrElse(0) { "" },
                anchor = fields.getOrElse(1) { "" },
                depth = fields.getOrNull(2)?.toIntOrNull() ?: 0,
            )
        }

    override fun title(): String = CrengineNative.nativeTitle(handle)

    override fun authors(): String = CrengineNative.nativeAuthors(handle)

    override fun contentLanguage(): String = CrengineNative.nativeLanguage(handle)

    override fun currentAnchor(): String = CrengineNative.nativeCurrentAnchor(handle)

    override fun currentPage(): Int = CrengineNative.nativeCurrentPage(handle)

    override fun seekToAnchor(anchor: String) {
        CrengineNative.nativeSeekToAnchor(handle, anchor)
    }

    override fun seekToProgress(fraction: Float) {
        CrengineNative.nativeSeekToProgress(handle, fraction)
    }

    override fun search(query: String): List<SearchHit> =
        parseRecords(CrengineNative.nativeSearch(handle, query, MAX_SEARCH_HITS)) { fields ->
            SearchHit(
                anchor = fields.getOrElse(0) { "" },
                snippet = fields.getOrElse(1) { "" },
            )
        }

    override fun wordAt(page: Int, x: Int, y: Int): WordHit? {
        val raw = CrengineNative.nativeXPointerAtPoint(handle, page, x, y)
        if (raw.isEmpty()) return null
        val f = raw.split(FIELD_SEP)
        if (f.size < 6) return null
        return WordHit(
            xpointer = f[0],
            word = f[1],
            rect = IntRect(f[2].toInt(), f[3].toInt(), f[4].toInt(), f[5].toInt()),
        )
    }

    override fun rectsFor(page: Int, xpointers: List<String>): Map<String, IntRect> {
        if (xpointers.isEmpty()) return emptyMap()
        val raw = CrengineNative.nativeRectsForXPointers(handle, page, xpointers.toTypedArray())
        if (raw.isEmpty()) return emptyMap()
        return raw.split(RECORD_SEP).filter { it.isNotEmpty() }.mapNotNull { rec ->
            val ff = rec.split(FIELD_SEP)
            if (ff.size < 5) {
                null
            } else {
                ff[0] to IntRect(ff[1].toInt(), ff[2].toInt(), ff[3].toInt(), ff[4].toInt())
            }
        }.toMap()
    }

    override fun close() {
        CrengineNative.nativeClose(handle)
    }

    /** Converts em font size into a base pixel size for `setFontSize`. */
    private fun fontSizePx(fontSizeEm: Float): Int =
        (fontSizeEm * BASE_FONT_PX).toInt().coerceAtLeast(1)

    private fun <T> parseRecords(serialized: String, parse: (List<String>) -> T): List<T> {
        if (serialized.isEmpty()) return emptyList()
        return serialized.split(RECORD_SEP)
            .filter { it.isNotEmpty() }
            .map { parse(it.split(FIELD_SEP)) }
    }

    private companion object {
        const val RECORD_SEP = '\u001E'
        const val FIELD_SEP = '\u001F'
        const val BASE_FONT_PX = 24
        const val MAX_SEARCH_HITS = 200
    }
}
