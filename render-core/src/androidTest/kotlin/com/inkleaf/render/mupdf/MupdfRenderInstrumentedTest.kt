package com.inkleaf.render.mupdf

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E on device: renders one real fixture per format with MuPDF and checks that
 * page 0 has plausible dimensions and is not empty (dark pixels present).
 */
@RunWith(AndroidJUnit4::class)
class MupdfRenderInstrumentedTest {

    private val factory = MupdfDocumentFactory()

    private fun assetBytes(name: String): ByteArray =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { it.readBytes() }

    private fun renderFirstPage(asset: String, hint: String) {
        factory.open(assetBytes(asset), hint).use { doc ->
            assertTrue("page count > 0 for $asset", doc.pageCount() > 0)
            val page = doc.renderPage(index = 0, zoom = 2f, rotation = 0)
            assertTrue("width > 100 for $asset", page.width > 100)
            assertTrue("height > 100 for $asset", page.height > 100)
            val darkPixels = page.pixels.count { argb ->
                val r = (argb shr 16) and 0xff; val g = (argb shr 8) and 0xff; val b = argb and 0xff
                (r + g + b) / 3 < 80
            }
            assertTrue("not empty (dark pixels) for $asset, was $darkPixels", darkPixels > 300)
        }
    }

    @Test fun renders_cbz() = renderFirstPage("sample.cbz", ".cbz")
    @Test fun renders_pdf() = renderFirstPage("sample.pdf", ".pdf")
    @Test fun renders_epub() = renderFirstPage("sample.epub", ".epub")

    /**
     * Render contract: [MupdfDocument.pageSize] returns positive dimensions, and the zoom
     * scales the bitmap edges linearly (zoom=2 ≈ double edge length, ± rounding). A
     * broken zoom/bounds path would fail here instead of only in the reader. PDF as a
     * vector fixture → deterministic dimensions.
     */
    @Test fun pageSize_and_zoom_scale_deterministically() {
        factory.open(assetBytes("sample.pdf"), ".pdf").use { doc ->
            val size = doc.pageSize(0)
            assertTrue("pageSize positive, was ${size.width}x${size.height}", size.width > 0 && size.height > 0)

            val at1 = doc.renderPage(index = 0, zoom = 1f, rotation = 0)
            val at2 = doc.renderPage(index = 0, zoom = 2f, rotation = 0)
            assertTrue("width scales ~x2 with zoom, was ${at1.width}->${at2.width}", Math.abs(at1.width * 2 - at2.width) <= 2)
            assertTrue("height scales ~x2 with zoom, was ${at1.height}->${at2.height}", Math.abs(at1.height * 2 - at2.height) <= 2)
            assertTrue("pixel buffer matches the dimensions", at2.pixels.size == at2.width * at2.height)
        }
    }
}
