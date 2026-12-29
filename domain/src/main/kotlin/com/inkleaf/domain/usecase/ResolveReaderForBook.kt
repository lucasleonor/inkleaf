package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ImageReaderMode

/**
 * Result of the format-first reader resolution ([ResolveReaderForBook]).
 */
sealed interface ReaderResolution {
    /** EPUB always opens the novel (reflow) reader, regardless of content type. */
    data object Novel : ReaderResolution

    /** Image file (CBZ/CBR/PDF) with a known content type -> this image viewer. */
    data class Image(val mode: ImageReaderMode) : ReaderResolution

    /** Image file but the content type is unknown -> ask the user (popup event). */
    data object UnknownContentType : ReaderResolution

    /** Invalid combination: non-EPUB file + ContentType NOVEL -> viewer-mode selection dialog. */
    data object InvalidNovel : ReaderResolution
}

/**
 * Format-first reader resolution: checks [BookFormat] first, then [ContentType].
 *
 * 1. `EPUB` -> always the novel reader.
 * 2. `CBZ`/`CBR`/`PDF` -> check the content type: MANGA -> [ImageReaderMode.PAGED],
 *    COMIC -> [ImageReaderMode.COMIC], WEBTOON -> [ImageReaderMode.WEBTOON],
 *    NOVEL -> [ReaderResolution.InvalidNovel], null (unknown) ->
 *    [ReaderResolution.UnknownContentType].
 */
class ResolveReaderForBook {

    operator fun invoke(format: BookFormat, contentType: ContentType?): ReaderResolution = when {
        format == BookFormat.EPUB -> ReaderResolution.Novel
        contentType == null -> ReaderResolution.UnknownContentType
        else -> when (contentType) {
            ContentType.MANGA -> ReaderResolution.Image(ImageReaderMode.PAGED)
            ContentType.COMIC -> ReaderResolution.Image(ImageReaderMode.COMIC)
            ContentType.WEBTOON -> ReaderResolution.Image(ImageReaderMode.WEBTOON)
            ContentType.NOVEL -> ReaderResolution.InvalidNovel
        }
    }
}
