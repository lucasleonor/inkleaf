package com.inkleaf.source.opds

/**
 * A single Atom entry from an OPDS feed.
 * [coverHref] is null when no cover link is present.
 * [acquisitionHref] is null when no acquisition link is present.
 *
 * OPDS-PSE (Page Streaming Extension): [pseTemplateHref] is the href template of the
 * streaming link with a `{pageNumber}` placeholder (0-based per spec), [pseCount] the
 * page count. Both null when the entry offers no PSE streaming (EPUB/PDF, or
 * a server without PSE) — then the reader reads the book whole-file via the acquisition link.
 */
data class OpdsEntry(
    val id: String,
    val title: String,
    val coverHref: String?,
    val acquisitionHref: String?,
    val acquisitionType: String?,
    val pseCount: Int? = null,
    val pseTemplateHref: String? = null,
    /**
     * Href of the navigation subsection link (hierarchical catalog): points from a
     * series entry to its acquisition feed (book level). `null` for book/flat entries.
     */
    val navigationHref: String? = null,
)

/**
 * A parsed OPDS feed: the [entries] plus the feed-wide pagination cursor [nextHref]
 * (href of the `<link rel="next">` directly under `<feed>`; `null` = last page). OPDS paginates
 * cursor-based — the next page is only addressable via this link, not via `?page=N`.
 */
data class OpdsFeed(
    val entries: List<OpdsEntry>,
    val nextHref: String? = null,
)
