package com.inkleaf.app

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.render.mupdf.MupdfDocumentFactory
import com.inkleaf.source.opds.OpdsSourceFactory
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * OPDS canary (smoke test from `source-agnostic-integration.md`): browse **and read** via
 * an **OPDS** source, end-to-end on the device, **without a single line of Komga code** in the path.
 *
 * Proves the seam: the source is only used as a [BrowsableSource] via the [SourceManager];
 * `downloadFile` delivers the bytes via the acquisition link; MuPDF (seam B) renders them. OPDS
 * in this app is download-/reflow-only — reading therefore happens via the download path, not
 * via `openPage`. This is exactly what this test covers.
 */
@RunWith(AndroidJUnit4::class)
class OpdsCanaryInstrumentedTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer(); server.start() }
    @After fun tearDown() { server.shutdown() }

    /** Minimal, valid CBZ (ZIP with one PNG) — MuPDF can open it as a 1-page document. */
    private fun cbzWithOnePage(): ByteArray {
        val png = ByteArrayOutputStream().use { out ->
            Bitmap.createBitmap(4, 6, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        return ByteArrayOutputStream().use { bytes ->
            ZipOutputStream(bytes).use { zip ->
                zip.putNextEntry(ZipEntry("001.png"))
                zip.write(png)
                zip.closeEntry()
            }
            bytes.toByteArray()
        }
    }

    @Test
    fun opds_browse_and_read_works_without_komga() = runBlocking {
        val catalog = """<?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry><title>Canary Saga 01</title><id>urn:canary:1</id>
                <link rel="http://opds-spec.org/image/thumbnail" href="/cover/1.png" type="image/png"/>
                <link rel="http://opds-spec.org/acquisition" href="/dl/1.cbz" type="application/x-cbz"/>
              </entry>
            </feed>""".trimIndent()

        // browse() reads the catalog; downloadFile() follows the acquisition link → CBZ bytes.
        server.enqueue(MockResponse().setBody(catalog))                                  // browse
        server.enqueue(MockResponse().setBody(catalog))                                  // downloadFile: resolve entry
        server.enqueue(MockResponse().setBody(Buffer().write(cbzWithOnePage())))         // downloadFile: bytes

        // The source is ONLY used via the seam — registered in the SourceManager, typed as BrowsableSource.
        val sources = SourceManager()
        val opds = OpdsSourceFactory.create(name = "Canary", catalogUrl = server.url("/opds").toString())
        sources.register(opds)
        val source = sources.get(opds.id) as BrowsableSource

        // 1) Browse via OPDS.
        val series = source.browse(0, com.inkleaf.domain.source.SourceFilter()).items
        assertEquals(1, series.size)
        assertEquals("Canary Saga 01", series.first().title)

        // 2) Read: bytes via the seam, rendering via MuPDF (seam B) — no Komga in the path.
        val fileBytes = source.downloadFile(series.first().remoteId)
        val doc = MupdfDocumentFactory().open(fileBytes, ".cbz")
        assertTrue("CBZ should have at least one page", doc.pageCount() >= 1)
        val page = doc.renderPage(0, zoom = 1f, rotation = 0)
        assertTrue("Rendered page has pixels", page.width > 0 && page.height > 0)
        doc.close()
    }
}
