package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.domain.model.Series

/**
 * Determines the reading mode per book by a fixed priority rule (seam B).
 * Full rationale: docs/domain/viewer-type-resolution.md.
 *
 * 1. Series override (manual)     -> map(override)
 * 2. Book format EPUB             -> NOVEL
 * 3. Reading direction VERTICAL/WEBTOON -> WEBTOON
 * 4. Library default (fallback)   -> map(fallback)
 * 5. Auto suggestion (pixel heuristic) -> map(auto)
 * 6. Archive format (CBZ/CBR/PDF) -> PAGED
 * 7. otherwise                    -> PAGED
 *
 * The library default (step 4) deliberately comes BEFORE the format default:
 * webtoons are almost always CBZ, so an explicit WEBTOON library tag must beat
 * the format default (PAGED) - otherwise the library default would be
 * ineffective for comics.
 *
 * The auto suggestion (step 5) is a persisted pixel heuristic
 * (B/W-vs-color -> MANGA/COMIC, long strips -> WEBTOON). It only fills the gap
 * when neither manual override nor server reading direction nor library
 * default apply - all three deliberately beat it.
 */
class ResolveViewerType {

    operator fun invoke(
        series: Series,
        book: Book,
        fallback: ContentType?,
        auto: ContentType? = null,
    ): ReaderKind {
        series.contentTypeOverride?.let { return map(it) }
        if (book.format == BookFormat.EPUB) return ReaderKind.NOVEL
        if (series.readingDirection == ReadingDirection.VERTICAL ||
            series.readingDirection == ReadingDirection.WEBTOON
        ) {
            return ReaderKind.WEBTOON
        }
        fallback?.let { return map(it) }
        auto?.let { return map(it) }
        if (book.format == BookFormat.CBZ ||
            book.format == BookFormat.CBR ||
            book.format == BookFormat.PDF
        ) {
            return ReaderKind.PAGED
        }
        return ReaderKind.PAGED
    }

    /**
     * Shelf default viewer without a concrete book (e.g. for browsing a group):
     * derived only from the shelf content type. Per-book signals (format, reading
     * direction) only apply in [invoke] once a book is opened.
     */
    fun forContentType(type: ContentType): ReaderKind = map(type)

    private fun map(type: ContentType): ReaderKind = when (type) {
        ContentType.MANGA -> ReaderKind.PAGED
        ContentType.COMIC -> ReaderKind.COMIC
        ContentType.WEBTOON -> ReaderKind.WEBTOON
        ContentType.NOVEL -> ReaderKind.NOVEL
    }
}
