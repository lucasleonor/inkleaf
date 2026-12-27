package com.inkleaf.source.opds

import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.PageRef
import com.inkleaf.domain.source.PagedResult
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.domain.source.SourceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** PSE href placeholder for the page number (0-based per the PSE spec). */
private const val PSE_PAGE_PLACEHOLDER = "{pageNumber}"

/**
 * OPDS catalog as a [BrowsableSource]. Reads an Atom feed via OkHttp and maps
 * entries onto [Series] and [Book].
 *
 * **Catalog shape — two ways:**
 * - **Hierarchical (Komga/Kavita/Stump/Ubooquity/Calibre):** the configured `catalogUrl` feed
 *   lists *series* as navigation entries (`navigationHref` = subsection link). [browse] shows
 *   them; [books] **follows** the subsection link to the series' acquisition feed and reads the
 *   books there. One navigation level (series→books); deeper trees are not yet covered.
 * - **Flat:** `catalogUrl` directly lists acquisition entries, each entry is both series and book
 *   (backward compatibility) — [books] then returns the entry itself.
 *
 * **Reading path — two ways, depending on server capability:**
 * - **PSE (OPDS Page Streaming Extension):** if an entry carries a PSE stream link
 *   (`pseTemplateHref`/`pseCount`), [pages] returns real [PageRef]s and [openPage] streams the
 *   single page — the reader paginates without a full download (same path as Komga).
 * - **whole-file:** without PSE, [pages] returns an empty list → the reader loads the whole
 *   book via [downloadFile] (MuPDF/reflow). EPUB/PDF always go this way.
 *
 * **Identity & cache:** `remoteId` stays the stable OPDS `<id>` (progress/DB survive). Since book
 * operations ([pages]/[openPage]/[downloadFile]/[coverBytes]) only get the `remoteId` but the
 * required URLs live in the feed entry, parsed entries are cached in [entriesById]
 * (immutable URLs/templates → no staleness concern), and series subsection feeds in
 * [seriesAcqFeed]. The reading path always calls [browse]→[books] before opening → cache warm; cold
 * book ops refetch the `catalogUrl` feed best-effort (covers the flat case).
 *
 * Authentication: optional Basic auth via [username]/[password].
 * OPDS servers (including Komga) do not accept an `X-API-Key` header on the OPDS endpoint.
 */
class OpdsSource internal constructor(
    override val id: Long,
    override val name: String,
    private val catalogUrl: String,
    private val client: OkHttpClient,
    private val parser: OpdsFeedParser = OpdsFeedParser(),
    private val username: String? = null,
    private val password: String? = null,
) : BrowsableSource {

    override val kind: SourceKind = SourceKind.OPDS

    private val baseUrl: HttpUrl = catalogUrl.toHttpUrl()

    /** Every parsed entry (series and book) ever seen, keyed by OPDS `<id>` — source for book ops. */
    @Volatile private var entriesById: Map<String, OpdsEntry> = emptyMap()

    /** Series `remoteId` → absolute URL of its acquisition (books) feed (from the subsection link). */
    @Volatile private var seriesAcqFeed: Map<String, String> = emptyMap()

    /** Book `remoteId` → `remoteId` of the series whose feed it was discovered in (for [seriesIdOf]). */
    @Volatile private var bookSeries: Map<String, String> = emptyMap()

    /**
     * Page number → absolute URL of that browse page. OPDS paginates cursor-based
     * (`<link rel="next">`), not via `?page=N` — page `n+1` is only addressable after
     * page `n` has been fetched. [browse] is called sequentially (0,1,2,…) and fills the next
     * URL each step. Page 0 is always the `catalogUrl`.
     */
    @Volatile private var pageUrls: Map<Int, String> = mapOf(0 to catalogUrl)

    /**
     * Resolves an entry by `remoteId`. Cache hit preferred; on a cold cache the `catalogUrl` feed
     * is refetched once.
     *
     * **Known limitation (hierarchical + cold):** in the hierarchical catalog, `catalogUrl` only
     * carries series navigation entries, not the books. If a book op is called without [books]
     * having loaded the series feed first (e.g. process restart straight into the reader), the book
     * stays unknown → the catalog refetch won't find it. The normal reading path
     * library→series detail→reader always calls [books] first → cache warm. Hardening
     * (persisting book→feed) is a TODO.
     */
    private suspend fun entryFor(remoteId: String): OpdsEntry? =
        entriesById[remoteId] ?: run { fetchFeed(catalogUrl); entriesById[remoteId] }

    /**
     * One page of series. Follows the cursor-based `<link rel="next">`: page `n` caches the URL
     * of page `n+1`, so the sequential call 0,1,2,… pages through the whole catalog.
     * A not-yet-discovered (non-sequentially requested) page returns empty.
     */
    override suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series> {
        val url = pageUrls[page] ?: return PagedResult(items = emptyList(), hasNextPage = false)
        val feed = fetchFeed(url)
        val nextUrl = feed.nextHref?.let { baseUrl.resolve(it)?.toString() ?: it }
        if (nextUrl != null) pageUrls = pageUrls + (page + 1 to nextUrl)
        return PagedResult(items = feed.entries.map { it.toSeries() }, hasNextPage = nextUrl != null)
    }

    override suspend fun search(query: String, page: Int): PagedResult<Series> {
        val url = baseUrl.newBuilder().addQueryParameter("query", query).build().toString()
        val series = fetchFeed(url).entries.map { it.toSeries() }
        return PagedResult(items = series, hasNextPage = false)
    }

    /**
     * Books of a series. Hierarchical: follow the series' subsection link to its acquisition feed
     * and map the book entries there. Flat: the series entry *is* the book.
     */
    override suspend fun books(seriesRemoteId: String): List<Book> {
        // The parent feed must have been seen at least once so the subsection link is known.
        if (seriesAcqFeed[seriesRemoteId] == null && entriesById[seriesRemoteId] == null) {
            fetchFeed(catalogUrl)
        }
        seriesAcqFeed[seriesRemoteId]?.let { acqFeedUrl ->
            val entries = fetchFeed(acqFeedUrl).entries.filter { it.isReadable() }
            bookSeries = bookSeries + entries.associate { it.id to seriesRemoteId }
            return entries.map { it.toBook() }
        }
        // Flat case: no subsection link → the series entry itself is the book.
        val entry = entriesById[seriesRemoteId] ?: return emptyList()
        return if (entry.isReadable()) listOf(entry.toBook()) else emptyList()
    }

    /** An entry is readable as a book if it carries a download or PSE stream link. */
    private fun OpdsEntry.isReadable(): Boolean = acquisitionHref != null || pseCount != null

    /**
     * OPDS Atom entries carry no rich series metadata (no summary, status or genre). Therefore
     * returns at most the minimum known from the feed (title + cover) or `null` if no matching
     * entry exists.
     */
    override suspend fun seriesDetail(seriesRemoteId: String): Series? =
        entryFor(seriesRemoteId)?.toSeries()

    /**
     * Returns [PageRef]s page by page if the entry offers PSE (`pseCount`/`pseTemplateHref`).
     * Each [PageRef] carries the absolute page URL with the 0-based number substituted. Without
     * PSE → empty list, the reader then falls back to the whole-file download.
     */
    override suspend fun pages(bookRemoteId: String): List<PageRef> {
        val entry = entryFor(bookRemoteId) ?: return emptyList()
        val count = entry.pseCount ?: return emptyList()
        val template = entry.pseTemplateHref ?: return emptyList()
        return (1..count).map { n ->
            PageRef(
                index = n - 1,
                bookRemoteId = bookRemoteId,
                pageNumber = n,
                url = baseUrl.resolve(pseHref(template, n))?.toString().orEmpty(),
            )
        }
    }

    /**
     * Streams a single PSE page. The stream template comes from the [entriesById] cache
     * (warmed by [pages]/[books]); if missing, the feed is refetched once. If the entry has no
     * PSE, there is no streamable page → [UnsupportedOperationException] (the reader reads such
     * books via [downloadFile], not via this path).
     */
    override suspend fun openPage(ref: PageRef): ByteArray {
        val template = entryFor(ref.bookRemoteId)?.pseTemplateHref
            ?: throw UnsupportedOperationException(
                "OPDS entry '${ref.bookRemoteId}' offers no PSE streaming — read via download",
            )
        val absoluteUrl = baseUrl.resolve(pseHref(template, ref.pageNumber))
            ?: error("Invalid PSE href for page ${ref.pageNumber}")
        return withContext(Dispatchers.IO) {
            val request = buildRequest(absoluteUrl.toString())
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) {
                    "Page fetch failed: HTTP ${response.code} for $absoluteUrl"
                }
                response.body!!.bytes()
            }
        }
    }

    /** Substitutes the 0-based page number into the PSE template (`{pageNumber}`, spec = 0-based). */
    private fun pseHref(template: String, pageNumber: Int): String =
        template.replace(PSE_PAGE_PLACEHOLDER, (pageNumber - 1).toString())

    /**
     * Downloads the book via the acquisition link and returns the raw bytes.
     * OPDS downloads the file in one piece (no stream progress) — [onProgress] is therefore
     * reported best-effort exactly once at the end with `(size, size)`.
     */
    override suspend fun downloadFile(
        bookRemoteId: String,
        onProgress: (read: Long, total: Long) -> Unit,
    ): ByteArray {
        val entry = entryFor(bookRemoteId)
            ?: error("No OPDS entry with ID '$bookRemoteId' found")
        val href = entry.acquisitionHref
            ?: error("Entry '$bookRemoteId' has no acquisition link")
        val absoluteUrl = baseUrl.resolve(href)
            ?: error("Invalid acquisition href: $href")
        return withContext(Dispatchers.IO) {
            val request = buildRequest(absoluteUrl.toString())
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) {
                    "Download failed: HTTP ${response.code} for $absoluteUrl"
                }
                response.body!!.bytes().also { onProgress(it.size.toLong(), it.size.toLong()) }
            }
        }
    }

    /**
     * Loads the entry's cover (thumbnail/image link). In the flat OPDS catalog the same entry
     * carries series and book cover — [isSeriesCover] therefore doesn't matter.
     * Without a cover link → empty bytes (the UI then shows the placeholder).
     */
    override suspend fun coverBytes(remoteId: String, isSeriesCover: Boolean): ByteArray {
        val href = entryFor(remoteId)?.coverHref ?: return ByteArray(0)
        val absoluteUrl = baseUrl.resolve(href) ?: return ByteArray(0)
        return withContext(Dispatchers.IO) {
            val request = buildRequest(absoluteUrl.toString())
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) ByteArray(0) else response.body?.bytes() ?: ByteArray(0)
            }
        }
    }

    /**
     * Series of a book. Hierarchical: the parent series discovered during the [books] call from
     * the [bookSeries] cache. Flat (or unknown): the entry is its own series → book ID.
     */
    override suspend fun seriesIdOf(bookRemoteId: String): String =
        bookSeries[bookRemoteId] ?: bookRemoteId

    private suspend fun fetchFeed(url: String): OpdsFeed = withContext(Dispatchers.IO) {
        val request = buildRequest(url)
        val xml = client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Feed fetch failed: HTTP ${response.code} for $url" }
            response.body!!.string()
        }
        val feed = parser.parseFeed(xml)
        // Merge this feed's entries + series subsection feeds into the caches
        // (immutable URLs/templates → for later book ops, no staleness concern).
        entriesById = entriesById + feed.entries.associateBy { it.id }
        val navs = feed.entries.mapNotNull { e ->
            e.navigationHref?.let { e.id to (baseUrl.resolve(it)?.toString() ?: it) }
        }
        if (navs.isNotEmpty()) seriesAcqFeed = seriesAcqFeed + navs
        feed
    }

    /** Builds a [Request] with an optional Basic-Auth header. */
    private fun buildRequest(url: String): Request {
        val builder = Request.Builder().url(url)
        if (!username.isNullOrEmpty() && !password.isNullOrEmpty()) {
            builder.header("Authorization", Credentials.basic(username, password))
        }
        return builder.build()
    }

    private fun OpdsEntry.toSeries(): Series = Series(
        id = 0L,
        sourceId = this@OpdsSource.id,
        remoteId = id,
        title = title,
        coverUrl = coverHref?.let { baseUrl.resolve(it)?.toString() },
    )

    private fun OpdsEntry.toBook(): Book = Book(
        id = 0L,
        sourceId = this@OpdsSource.id,
        seriesId = 0L,
        remoteId = id,
        title = title,
        format = opdsTypeToFormat(acquisitionType),
        pageCount = pseCount ?: 0,
    )
}

/** Builds an [OpdsSource] from name, catalog URL and optional credentials. */
object OpdsSourceFactory {

    /**
     * Creates an [OpdsSource]. Optional Basic-Auth credentials ([username]/[password])
     * are sent as an `Authorization` header on all requests (feed fetch, download, cover).
     * Komga OPDS does not accept an `X-API-Key` header — Basic auth is the correct way.
     */
    fun create(
        name: String,
        catalogUrl: String,
        username: String? = null,
        password: String? = null,
    ): OpdsSource {
        val client = OkHttpClient.Builder().build()
        val id = SourceId.of(name, SourceKind.OPDS, catalogUrl)
        return OpdsSource(
            id = id,
            name = name,
            catalogUrl = catalogUrl,
            client = client,
            username = username,
            password = password,
        )
    }
}
