package com.inkleaf.app.ui.reader

import com.inkleaf.domain.model.ImageReaderMode
import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.ui.common.UiError
import com.inkleaf.domain.reader.WebtoonStrip

sealed interface ReaderContent {
    data object Loading : ReaderContent
    /**
     * Page-list content: a flat, ordered list of [ReaderPageImage] the reader shows one per page.
     * The page model is **uniform** — each entry is either a streamed
     * [com.inkleaf.app.data.coil.SourceImage] (Komga/Kavita/OPDS-PSE, resolved via `openPage`)
     * or a [com.inkleaf.app.data.coil.RenderedPageImage] (downloaded/whole-file book, rendered
     * by MuPDF). The reader host dispatches this on [ImageReaderMode] (paged/comic/webtoon), so a
     * whole-file book honours its resolved viewer type just like a streamed one.
     */
    data class Pages(
        val pages: List<ReaderPageImage>,
        val initialPage: Int,
    ) : ReaderContent
    /**
     * Webtoon mode: pages of **all chapters** of the series seamlessly in sequence.
     * [pages] is the flat, cross-chapter image list; [strip]
     * maps the global index to chapter + page (for chapter-accurate progress).
     * [initialPage] is the global start index.
     */
    data class Webtoon(
        val pages: List<ReaderPageImage>,
        val initialPage: Int,
        val strip: WebtoonStrip,
    ) : ReaderContent
    /**
     * Novel mode (EPUB): the [NovelReaderViewModel] opens the book itself via the
     * crengine reflow engine. This marker only signals the mode to the reader host —
     * the bytes are loaded by the novel reader via the same mechanism.
     */
    data object Novel : ReaderContent
    data class Error(val error: UiError) : ReaderContent
}
