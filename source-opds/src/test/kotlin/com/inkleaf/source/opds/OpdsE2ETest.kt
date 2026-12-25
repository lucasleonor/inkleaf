package com.inkleaf.source.opds

import com.inkleaf.domain.source.SourceFilter
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * End-to-end test: a simulated OPDS catalog delivers a feed → browse →
 * first series → downloadFile → bytes. Proves the complete flow through the
 * OPDS source without real networking.
 */
class OpdsE2ETest {

    private val server = MockWebServer()

    @AfterTest fun tearDown() = server.shutdown()

    @Test
    fun `browse to downloadFile as one continuous flow`() = runTest {
        // 1. Feed for browse
        server.enqueue(MockResponse().setBody("""<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Vinland Saga 01</title><id>urn:vs:1</id>
    <link rel="http://opds-spec.org/image/thumbnail" href="/cover/1.jpg" type="image/jpeg"/>
    <link rel="http://opds-spec.org/acquisition" href="/dl/1.cbz" type="application/x-cbz"/></entry>
  <entry><title>Mistborn</title><id>urn:mb:1</id>
    <link rel="http://opds-spec.org/acquisition" href="/dl/mb.epub" type="application/epub+zip"/></entry>
</feed>""").addHeader("Content-Type", "application/atom+xml"))

        // 2. The actual file — no second feed fetch needed: browse has already
        //    cached the entry, downloadFile resolves it without a re-fetch.
        server.enqueue(MockResponse().setBody("CBZ_FILE_CONTENT"))

        val source = OpdsSourceFactory.create(
            name = "E2E catalog",
            catalogUrl = server.url("/opds/v1.2/catalog").toString()
        )

        // browse: two series are read from the feed
        val browseResult = source.browse(page = 0, filter = SourceFilter())
        assertEquals(2, browseResult.items.size)
        assertEquals(false, browseResult.hasNextPage)

        val firstSeries = browseResult.items.first()
        assertEquals("Vinland Saga 01", firstSeries.title)
        assertEquals("urn:vs:1", firstSeries.remoteId)
        assertNotNull(firstSeries.coverUrl)
        assertTrue(firstSeries.coverUrl!!.contains("/cover/1.jpg"))

        // downloadFile: returns the raw bytes of the acquisition link
        val bytes = source.downloadFile(firstSeries.remoteId)
        assertEquals("CBZ_FILE_CONTENT", bytes.decodeToString())

        // Check requests: only feed (browse) + download — the entry cache saves the re-fetch.
        val feedRequest = server.takeRequest()
        assertTrue(feedRequest.path!!.contains("catalog"), "First request: ${feedRequest.path}")
        val downloadRequest = server.takeRequest()
        assertTrue(downloadRequest.path!!.endsWith("/dl/1.cbz"), "Download path: ${downloadRequest.path}")
    }
}
