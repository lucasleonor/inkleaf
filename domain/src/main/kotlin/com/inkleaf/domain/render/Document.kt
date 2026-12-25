package com.inkleaf.domain.render

/** Pixel dimensions of a page at native resolution. */
data class PageSize(val width: Int, val height: Int)

/**
 * A rendered page image: raw ARGB_8888 pixels + dimensions. Deliberately Android-free
 * (no android.graphics.Bitmap), so the domain module stays pure. The
 * MuPDF wrapper in :render-core (plan 2) fills this and converts to Bitmap.
 */
data class RenderedPage(val width: Int, val height: Int, val pixels: IntArray) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is RenderedPage &&
            width == other.width && height == other.height && pixels.contentEquals(other.pixels))

    override fun hashCode(): Int =
        (width * 31 + height) * 31 + pixels.contentHashCode()
}

/**
 * Seam B: shared render abstraction across all formats. MuPDF covers
 * cbz/cbr/pdf and EPUB reflow; an alternative engine (e.g. crengine for
 * EPUB) can later step in behind it without touching reader/UI.
 */
interface Document : AutoCloseable {
    fun pageCount(): Int
    fun pageSize(index: Int): PageSize
    /** Renders page [index] scaled by [zoom], rotated by [rotation]° (0/90/180/270). */
    fun renderPage(index: Int, zoom: Float, rotation: Int): RenderedPage
}

/** Opens a document from raw bytes. [formatHint] = file extension (e.g. ".cbz"). */
interface DocumentFactory {
    fun open(bytes: ByteArray, formatHint: String): Document

    /** Opens the document directly from a file path — avoids loading the whole file into the heap. */
    fun openFile(path: String, formatHint: String): Document
}

/** Thrown when a whole-file document cannot be opened (corrupt or unsupported file). */
class DocumentOpenException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Table-of-contents entry: title, stable anchor, nesting depth (0 = top level). */
data class Chapter(val title: String, val anchor: String, val depth: Int)

/** Full-text search hit: stable anchor to the location + context snippet. */
data class SearchHit(val anchor: String, val snippet: String)

/** A rectangle in page-relative pixels (origin = top-left of the rendered page bitmap). */
data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** A word hit from a tap: its stable xpointer, the word text, and its page-relative rect. */
data class WordHit(val xpointer: String, val word: String, val rect: IntRect)

/**
 * Reflowable document (novel): re-layout, TOC, stable anchors, search. Engine-neutral,
 * so the concrete EPUB engine can later step in behind it without touching reader/UI.
 */
interface ReflowableDocument : Document {
    /** Applies new typography and re-lays out the document. */
    fun applyLayout(cfg: ReflowConfig)
    /** Table of contents as a flat, depth-marked list. */
    fun chapters(): List<Chapter>
    /** Anchor of the currently visible position — stable across re-layouts. */
    fun currentAnchor(): String
    /**
     * Page index (0-based) of the currently visible position in the **current** layout.
     * After [applyLayout] + [seekToAnchor] this yields the index the previously
     * remembered position now falls on — so the reader keeps the reading position across a
     * re-layout and can re-determine the page mapping of the chapter anchors.
     */
    fun currentPage(): Int
    /** Jumps to the position designated by [anchor]. */
    fun seekToAnchor(anchor: String)
    /** Jumps to the relative position [fraction] (0.0 = start, 1.0 = end). */
    fun seekToProgress(fraction: Float)
    /** Searches [query] in the full text and returns the hits in reading order. */
    fun search(query: String): List<SearchHit>
    /** Work title from the document metadata ("" if unknown) — for the page header. */
    fun title(): String = ""
    /** Author(s) from the document metadata ("" if unknown) — for the page header. */
    fun authors(): String = ""
    /** BCP-47 content language from the document metadata ("" if unknown). Engine-neutral default. */
    fun contentLanguage(): String = ""

    /**
     * The word at page-relative pixel ([x],[y]) on [page], or null if no word is there.
     *
     * [page] is the 0-based index of the page currently displayed by the caller. The engine seeks
     * to it before the hit-test so the coordinate base matches the displayed bitmap even when the
     * caller renders from a cache that did not move the native view (otherwise the native "current
     * page" can lag the displayed page after back-navigation and the tap resolves the wrong page).
     * Default no-op so non-crengine engines need no change.
     */
    fun wordAt(page: Int, x: Int, y: Int): WordHit? = null

    /**
     * Page-relative rects for the [xpointers] that fall on [page] (others omitted), used to draw
     * bookmark markers. [page] is seeked to first for the same coordinate-base reason as [wordAt].
     * Default empty.
     */
    fun rectsFor(page: Int, xpointers: List<String>): Map<String, IntRect> = emptyMap()
}

/**
 * Opens reflowable documents (novels) behind seam B. The concrete engine
 * (crengine-ng) lives entirely in the render module; the `app` module only knows this
 * interface and never the implementation. The factory additionally encapsulates the
 * **process-wide, exactly-once** engine bootstrap (font manager + hyphenation patterns),
 * which must run before the first open — the caller does not need to know it.
 *
 * [viewportWidth]×[viewportHeight] is the pixel geometry to which the document
 * is re-laid out (geometry-determining instead of zoom in reflow mode).
 */
interface ReflowableDocumentFactory {
    fun open(
        bytes: ByteArray,
        formatHint: String,
        viewportWidth: Int,
        viewportHeight: Int,
    ): ReflowableDocument

    /**
     * Registers an additional reflowable-reader font at runtime (absolute TTF path).
     * Returns true if the engine's font manager has at least one usable font afterwards.
     * Default no-op so non-crengine factories need no change — the domain stays engine-free.
     */
    fun registerFont(absolutePath: String): Boolean = false
}
