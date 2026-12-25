package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.ViewerType

/**
 * Determines the reading mode per book by a fixed priority rule (seam B).
 * Full rationale: docs/domain/viewer-type-resolution.md.
 *
 * 1. series override (manual)         → map(override)
 * 2. book format EPUB                 → NOVEL
 * 3. reading direction VERTICAL/WEBTOON → WEBTOON
 * 4. library default (fallback)       → map(fallback)
 * 5. auto suggestion (pixel heuristic) → map(auto)
 * 6. archive format (CBZ/CBR/PDF)     → PAGED
 * 7. otherwise                        → PAGED
 *
 * The library default (step 4) is deliberately BEFORE the format default:
 * webtoons are almost always CBZ, so an explicit
 * WEBTOON library tag must beat the format default (PAGED) — otherwise the
 * library default for comics would remain ineffective.
 *
 * The auto suggestion (step 5) is a persisted pixel heuristic
 * (B/W-vs-color → MANGA/COMIC, long strips → WEBTOON). It only fills the
 * gap when neither manual override nor server reading direction nor
 * library default apply — all three deliberately beat it.
 */
class ResolveViewerType {

    operator fun invoke(
        series: Series,
        book: Book,
        fallback: ContentType?,
        auto: ContentType? = null,
    ): ViewerType {
        series.contentTypeOverride?.let { return map(it) }
        if (book.format == BookFormat.EPUB) return ViewerType.NOVEL
        if (series.readingDirection == ReadingDirection.VERTICAL ||
            series.readingDirection == ReadingDirection.WEBTOON
        ) {
            return ViewerType.WEBTOON
        }
        fallback?.let { return map(it) }
        auto?.let { return map(it) }
        if (book.format == BookFormat.CBZ ||
            book.format == BookFormat.CBR ||
            book.format == BookFormat.PDF
        ) {
            return ViewerType.PAGED
        }
        return ViewerType.PAGED
    }

    /**
     * shelf default viewer without a concrete book (e.g. for browsing a group):
     * derives solely from the shelf content type. Per-book signals (format, reading direction)
     * only apply in [invoke] when a book is opened.
     */
    fun forContentType(type: ContentType): ViewerType = map(type)

    private fun map(type: ContentType): ViewerType = when (type) {
        ContentType.MANGA -> ViewerType.PAGED
        ContentType.COMIC -> ViewerType.COMIC
        ContentType.WEBTOON -> ViewerType.WEBTOON
        ContentType.NOVEL -> ViewerType.NOVEL
    }
}
