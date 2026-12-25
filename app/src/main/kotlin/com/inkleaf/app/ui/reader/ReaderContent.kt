package com.inkleaf.app.ui.reader

import com.inkleaf.app.data.coil.ReaderPageImage
import com.inkleaf.app.ui.common.UiError
import com.inkleaf.domain.reader.WebtoonStrip

sealed interface ReaderContent {
    data object Loading : ReaderContent
    /**
     * Page-list content: a flat, ordered list of [ReaderPageImage] the reader shows one per page.
     * The page model is **uniform**  -  each entry is either a streamed
     * [com.inkleaf.app.data.coil.SourceImage] (Komga/Kavita/OPDS-PSE, resolved via `openPage`)
     * or a [com.inkleaf.app.data.coil.RenderedPageImage] (downloaded/whole-file book, rendered
     * by MuPDF). The reader host dispatches this on [ViewerMode] (paged/comic/webtoon), so a
     * whole-file book honours its resolved viewer type just like a streamed one.
     */
    data class Pages(
        val pages: List<ReaderPageImage>,
        val initialPage: Int,
    ) : ReaderContent
    /**
     * Webtoon mode: pages of **all chapters** of the series seamlessly in.
     * [pages] are the flat, cross-chapter image; [strip]
     * forms the global index on chapter + page (for chapter-precise progress).
     * [initialPage] is the global start.
     */
    data class Webtoon(
        val pages: List<ReaderPageImage>,
        val initialPage: Int,
        val strip: WebtoonStrip,
    ) : ReaderContent
    /**
     * Roman-Mode (EPUB): the [NovelReaderViewModel] opens the Book itself over the
     * crengine-Reflow-Engine. This Marker signals the Reader-Host only the
     * Mode  -  the Bytes loads the Novel-Reader over same Mechanism.
     */
    data object Novel : ReaderContent
    data class Error(val error: UiError) : ReaderContent
}
