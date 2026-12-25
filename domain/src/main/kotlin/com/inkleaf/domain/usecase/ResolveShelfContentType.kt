package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.Shelf

/**
 * Determines the shelf's `defaultContentType` of a series **path-independently** via its
 * container (library) membership — so the shelf tag (COMIC/MANGA/WEBTOON/NOVEL)
 * also applies when the series is opened not via the shelf but via browsing/search
 * (then the `shelfId` is missing).
 *
 * A series belongs to a shelf if the latter has a [com.inkleaf.domain.model.ShelfSource]
 * of the same source whose `containerIds` contains the series' `libraryId` — or is empty
 * (empty = whole source). The first matching shelf with a set `defaultContentType` wins.
 */
class ResolveShelfContentType {

    operator fun invoke(series: Series, shelves: List<Shelf>): ContentType? =
        shelves.firstOrNull { shelf ->
            shelf.defaultContentType != null && shelf.sources.any { source ->
                source.sourceId == series.sourceId &&
                    (source.containerIds.isEmpty() ||
                        (series.libraryId != null && series.libraryId in source.containerIds))
            }
        }?.defaultContentType
}
