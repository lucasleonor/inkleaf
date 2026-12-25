package com.inkleaf.source.opds

import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.source.SourceFilter
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpdsSourceTest {

    private val server = MockWebServer()

    private fun source(): OpdsSource =
        OpdsSourceFactory.create(name = "Test catalog", catalogUrl = server.url("/opds/v1.2/catalog").toString())

    @AfterTest fun tearDown() = server.shutdown()

    private val exampleFeed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Vinland Saga 01</title><id>urn:vs:1</id>
    <link rel="http://opds-spec.org/image/thumbnail" href="/cover/1.jpg" type="image/jpeg"/>
    <link rel="http://opds-spec.org/acquisition" href="/dl/1.cbz" type="application/x-cbz"/></entry>
  <entry><title>Mistborn</title><id>urn:mb:1</id>
    <link rel="http://opds-spec.org/acquisition" href="/dl/mb.epub" type="application/epub+zip"/></entry>
</feed>"""

    private val pseFeed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom" xmlns:pse="http://vaemendis.net/opds-pse/ns">
  <entry><title>Berserk 01</title><id>urn:bk:1</id>
    <link rel="http://opds-spec.org/image/thumbnail" href="/cover/bk.jpg" type="image/jpeg"/>
    <link rel="http://opds-spec.org/acquisition" href="/dl/bk.cbz" type="application/x-cbz"/>
    <link rel="http://vaemendis.net/opds-pse/stream" href="/books/bk/pages/{pageNumber}?zero_based=true" type="image/jpeg" pse:count="3"/>
  </entry>
</feed>"""

    /** Two PSE books with different stream templates — checks cache disambiguation per remoteId. */
    private val twoPseFeed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom" xmlns:pse="http://vaemendis.net/opds-pse/ns">
  <entry><title>Berserk 01</title><id>urn:bk:1</id>
    <link rel="http://vaemendis.net/opds-pse/stream" href="/books/bk/pages/{pageNumber}?zero_based=true" type="image/jpeg" pse:count="3"/>
  </entry>
  <entry><title>Gantz 01</title><id>urn:gz:1</id>
    <link rel="http://vaemendis.net/opds-pse/stream" href="/comics/gz/img/{pageNumber}.jpg" type="image/jpeg" pse:count="5"/>
  </entry>
</feed>"""

    @Test
    fun `browse parses two series from the feed`() = runTest {
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))

        val result = source().browse(page = 0, filter = SourceFilter())

        assertEquals(2, result.items.size)
        assertEquals("Vinland Saga 01", result.items[0].title)
        assertEquals("urn:vs:1", result.items[0].remoteId)
        assertEquals("Mistborn", result.items[1].title)
        assertEquals("urn:mb:1", result.items[1].remoteId)
    }

    @Test
    fun `browse sets coverUrl to an absolute value`() = runTest {
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))

        val result = source().browse(page = 0, filter = SourceFilter())

        val coverUrl = result.items[0].coverUrl
        assertTrue(coverUrl != null && coverUrl.startsWith("http"), "coverUrl should be absolute: $coverUrl")
        assertTrue(coverUrl.endsWith("/cover/1.jpg"), "coverUrl: $coverUrl")
    }

    @Test
    fun `browse reports no next page without a next link`() = runTest {
        // exampleFeed carries no <link rel="next"> → last (only) page.
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))

        val result = source().browse(page = 0, filter = SourceFilter())

        assertEquals(false, result.hasNextPage)
    }

    @Test
    fun `browse of an undiscovered page returns empty without an HTTP request`() = runTest {
        // Cursor model: page 5 is only addressable after sequential paging.
        // A jump there returns empty and triggers NO feed fetch.
        val result = source().browse(page = 5, filter = SourceFilter())

        assertTrue(result.items.isEmpty())
        assertEquals(false, result.hasNextPage)
        assertEquals(0, server.requestCount, "Jump page must not trigger a request")
    }

    @Test
    fun `books finds the book by remoteId`() = runTest {
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))

        val books = source().books("urn:vs:1")

        assertEquals(1, books.size)
        assertEquals("urn:vs:1", books[0].remoteId)
        assertEquals("Vinland Saga 01", books[0].title)
        assertEquals(BookFormat.CBZ, books[0].format)
        assertEquals(0, books[0].pageCount)
    }

    @Test
    fun `downloadFile returns the bytes of the acquisition link`() = runTest {
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))
        server.enqueue(MockResponse().setBody("CBZ_CONTENT"))

        val bytes = source().downloadFile("urn:vs:1")

        assertEquals("CBZ_CONTENT", bytes.decodeToString())
        val feedRequest = server.takeRequest()
        assertTrue(feedRequest.path!!.contains("catalog"))
        val dlRequest = server.takeRequest()
        assertTrue(dlRequest.path!!.endsWith("/dl/1.cbz"), "Download path: ${dlRequest.path}")
    }

    @Test
    fun `openPage throws UnsupportedOperationException without PSE`() = runTest {
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))
        val ref = com.inkleaf.domain.source.PageRef(
            index = 0, bookRemoteId = "urn:vs:1", pageNumber = 1, url = ""
        )
        val ex = assertFailsWith<UnsupportedOperationException> {
            source().openPage(ref)
        }
        // Thrown for the right reason (missing PSE), not because of a feed error.
        assertTrue(ex.message!!.contains("PSE"), "Message should mention PSE: ${ex.message}")
    }

    @Test
    fun `openPage fetches the template on a cold cache`() = runTest {
        // No preceding pages() → cache cold → openPage must fetch the feed itself (fallback branch).
        server.enqueue(MockResponse().setBody(pseFeed).addHeader("Content-Type", "application/atom+xml"))
        server.enqueue(MockResponse().setBody("COLD_PAGE"))

        val ref = com.inkleaf.domain.source.PageRef(
            index = 0, bookRemoteId = "urn:bk:1", pageNumber = 1, url = ""
        )
        val bytes = source().openPage(ref)

        assertEquals("COLD_PAGE", bytes.decodeToString())
        server.takeRequest() // feed refetch (fallback)
        val pageRequest = server.takeRequest()
        assertTrue(pageRequest.path!!.endsWith("/books/bk/pages/0?zero_based=true"), "Page path: ${pageRequest.path}")
    }

    @Test
    fun `openPage picks the right template among several PSE entries`() = runTest {
        server.enqueue(MockResponse().setBody(twoPseFeed).addHeader("Content-Type", "application/atom+xml"))
        server.enqueue(MockResponse().setBody("GZ_PAGE"))

        val src = source()
        src.pages("urn:bk:1") // warms the cache with BOTH templates
        val ref = com.inkleaf.domain.source.PageRef(
            index = 0, bookRemoteId = "urn:gz:1", pageNumber = 1, url = ""
        )
        val bytes = src.openPage(ref)

        assertEquals("GZ_PAGE", bytes.decodeToString())
        server.takeRequest() // feed (via pages)
        val pageRequest = server.takeRequest()
        assertTrue(pageRequest.path!!.endsWith("/comics/gz/img/0.jpg"), "Page path: ${pageRequest.path}")
    }

    @Test
    fun `pages without PSE returns an empty list`() = runTest {
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))
        val refs = source().pages("urn:vs:1")
        assertEquals(0, refs.size)
    }

    @Test
    fun `pages returns PSE page refs with 0-based URLs`() = runTest {
        server.enqueue(MockResponse().setBody(pseFeed).addHeader("Content-Type", "application/atom+xml"))

        val refs = source().pages("urn:bk:1")

        assertEquals(3, refs.size)
        assertEquals(listOf(1, 2, 3), refs.map { it.pageNumber })
        assertTrue(refs[0].url.endsWith("/books/bk/pages/0?zero_based=true"), "url[0]: ${refs[0].url}")
        assertTrue(refs[1].url.endsWith("/books/bk/pages/1?zero_based=true"), "url[1]: ${refs[1].url}")
        assertTrue(refs[2].url.endsWith("/books/bk/pages/2?zero_based=true"), "url[2]: ${refs[2].url}")
    }

    @Test
    fun `openPage streams the PSE page 0-based`() = runTest {
        server.enqueue(MockResponse().setBody(pseFeed).addHeader("Content-Type", "application/atom+xml"))
        server.enqueue(MockResponse().setBody("PAGE_2_BYTES"))

        val src = source()
        src.pages("urn:bk:1") // warms the PSE template cache
        val ref = com.inkleaf.domain.source.PageRef(
            index = 1, bookRemoteId = "urn:bk:1", pageNumber = 2, url = ""
        )
        val bytes = src.openPage(ref)

        assertEquals("PAGE_2_BYTES", bytes.decodeToString())
        server.takeRequest() // feed fetch (via pages)
        val pageRequest = server.takeRequest()
        assertTrue(pageRequest.path!!.endsWith("/books/bk/pages/1?zero_based=true"), "Page path: ${pageRequest.path}")
    }

    // --- Hierarchical navigation (Komga/Kavita shape: series feed → subsection → books feed) ---

    private val navFeed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Attack on Titan</title><id>s-aot</id>
    <link type="application/atom+xml;profile=opds-catalog;kind=navigation" rel="subsection" href="/opds/v1.2/series/s-aot"/></entry>
  <entry><title>Berserk</title><id>s-bk</id>
    <link type="application/atom+xml;profile=opds-catalog;kind=navigation" rel="subsection" href="/opds/v1.2/series/s-bk"/></entry>
</feed>"""

    private val aotBooksFeed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom" xmlns:pse="http://vaemendis.net/opds-pse/ns">
  <entry><title>AoT vol.01</title><id>b-aot1</id>
    <link rel="http://opds-spec.org/acquisition" href="/dl/aot1.cbz" type="application/zip"/>
    <link rel="http://vaemendis.net/opds-pse/stream" href="/books/b-aot1/pages/{pageNumber}" type="image/jpeg" pse:count="3"/></entry>
</feed>"""

    @Test
    fun `browse paginates sequentially via the next cursor`() = runTest {
        val page0 = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <link rel="next" href="/opds/v1.2/series?page=1"/>
  <entry><title>S1</title><id>s1</id></entry>
</feed>"""
        val page1 = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>S2</title><id>s2</id></entry>
</feed>"""
        server.enqueue(MockResponse().setBody(page0).addHeader("Content-Type", "application/atom+xml"))
        server.enqueue(MockResponse().setBody(page1).addHeader("Content-Type", "application/atom+xml"))

        val src = source()
        val r0 = src.browse(0, SourceFilter())
        assertEquals(listOf("s1"), r0.items.map { it.remoteId })
        assertTrue(r0.hasNextPage, "Page 0 should report a next page")

        val r1 = src.browse(1, SourceFilter()) // only addressable after page 0
        assertEquals(listOf("s2"), r1.items.map { it.remoteId })
        assertTrue(!r1.hasNextPage, "Page 1 is the last one")

        server.takeRequest() // page 0 (catalogUrl)
        val page1Request = server.takeRequest()
        assertTrue(page1Request.path!!.endsWith("/opds/v1.2/series?page=1"), "next-Cursor: ${page1Request.path}")
    }

    @Test
    fun `browse maps navigation entries to series`() = runTest {
        server.enqueue(MockResponse().setBody(navFeed).addHeader("Content-Type", "application/atom+xml"))

        val result = source().browse(page = 0, filter = SourceFilter())

        assertEquals(2, result.items.size)
        assertEquals(listOf("s-aot", "s-bk"), result.items.map { it.remoteId })
    }

    @Test
    fun `books follows the subsection link to the books feed`() = runTest {
        server.enqueue(MockResponse().setBody(navFeed).addHeader("Content-Type", "application/atom+xml"))      // catalog (cold)
        server.enqueue(MockResponse().setBody(aotBooksFeed).addHeader("Content-Type", "application/atom+xml")) // subsection

        val books = source().books("s-aot")

        assertEquals(1, books.size)
        assertEquals("b-aot1", books[0].remoteId)
        assertEquals(BookFormat.CBZ, books[0].format)
        assertEquals(3, books[0].pageCount)
        server.takeRequest() // catalog
        val subsectionRequest = server.takeRequest()
        assertTrue(subsectionRequest.path!!.endsWith("/opds/v1.2/series/s-aot"), "Subsection path: ${subsectionRequest.path}")
    }

    @Test
    fun `pages streams PSE after hierarchical books without a re-fetch`() = runTest {
        server.enqueue(MockResponse().setBody(navFeed).addHeader("Content-Type", "application/atom+xml"))
        server.enqueue(MockResponse().setBody(aotBooksFeed).addHeader("Content-Type", "application/atom+xml"))

        val src = source()
        src.books("s-aot") // warms entriesById with the book entry (incl. PSE)
        val refs = src.pages("b-aot1") // no third request — cache hit

        assertEquals(3, refs.size)
        assertTrue(refs[1].url.endsWith("/books/b-aot1/pages/1"), "url[1]: ${refs[1].url}")
    }

    @Test
    fun `pages without a preceding books does not find a hierarchical book`() = runTest {
        // Known limitation: cold cache + hierarchical catalog. catalogUrl only carries series nav
        // entries, not the book — without a preceding books() (which loads the books feed) the
        // book is unknown → empty pages (the reader falls back to whole-file, which then fails).
        server.enqueue(MockResponse().setBody(navFeed).addHeader("Content-Type", "application/atom+xml"))

        val refs = source().pages("b-aot1")

        assertEquals(0, refs.size)
    }

    @Test
    fun `seriesIdOf returns the parent series after books`() = runTest {
        server.enqueue(MockResponse().setBody(navFeed).addHeader("Content-Type", "application/atom+xml"))
        server.enqueue(MockResponse().setBody(aotBooksFeed).addHeader("Content-Type", "application/atom+xml"))

        val src = source()
        src.books("s-aot")

        assertEquals("s-aot", src.seriesIdOf("b-aot1"))
    }

    @Test
    fun `books takes pseCount as pageCount`() = runTest {
        server.enqueue(MockResponse().setBody(pseFeed).addHeader("Content-Type", "application/atom+xml"))

        val books = source().books("urn:bk:1")

        assertEquals(3, books[0].pageCount)
    }

    @Test
    fun `feed request carries the Authorization header when credentials are set`() = runTest {
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))
        val source = OpdsSourceFactory.create(
            name = "Auth test",
            catalogUrl = server.url("/opds/v1.2/catalog").toString(),
            username = "user",
            password = "secret",
        )
        source.browse(page = 0, filter = SourceFilter())
        val authHeader = server.takeRequest().getHeader("Authorization")
        assertNotNull(authHeader, "Authorization header missing although credentials are set")
        assertEquals(okhttp3.Credentials.basic("user", "secret"), authHeader)
    }

    @Test
    fun `feed request without credentials has no Authorization header`() = runTest {
        server.enqueue(MockResponse().setBody(exampleFeed).addHeader("Content-Type", "application/atom+xml"))
        source().browse(page = 0, filter = SourceFilter())
        assertNull(server.takeRequest().getHeader("Authorization"), "Authorization header must not be set without credentials")
    }
}
