package com.inkleaf.domain.source

/** Deterministically builds [PageRef]s from a page count — without network access, source-neutral.
 *  `url` stays empty; the source provides the bytes via [BrowsableSource.openPage]. */
fun buildPageRefs(bookRemoteId: String, pageCount: Int): List<PageRef> =
    (1..pageCount).map { n -> PageRef(index = n - 1, bookRemoteId = bookRemoteId, pageNumber = n, url = "") }
