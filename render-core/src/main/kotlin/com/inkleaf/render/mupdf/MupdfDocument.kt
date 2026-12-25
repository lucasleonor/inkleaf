package com.inkleaf.render.mupdf

import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.inkleaf.domain.render.Document
import com.inkleaf.domain.render.DocumentFactory
import com.inkleaf.domain.render.PageSize
import com.inkleaf.domain.render.RenderedPage
import com.artifex.mupdf.fitz.Document as FitzDocument

/**
 * MuPDF implementation of the render seam. Holds a native Fitz document; renders
 * pages into an Android bitmap and extracts the pixels into a [RenderedPage],
 * so the domain model stays Android-free. Not thread-safe — one instance per reading
 * session; [close] releases the native resources.
 */
class MupdfDocument(doc: FitzDocument) : Document {

    private val doc: FitzDocument = doc

    override fun pageCount(): Int = doc.countPages()

    override fun pageSize(index: Int): PageSize {
        val page = doc.loadPage(index)
        try {
            val b = page.bounds
            return PageSize(width = (b.x1 - b.x0).toInt(), height = (b.y1 - b.y0).toInt())
        } finally {
            page.destroy()
        }
    }

    override fun renderPage(index: Int, zoom: Float, rotation: Int): RenderedPage {
        val page = doc.loadPage(index)
        try {
            val bitmap = AndroidDrawDevice.drawPage(page, 72f * zoom, rotation)
            try {
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                return RenderedPage(width = w, height = h, pixels = pixels)
            } finally {
                bitmap.recycle()
            }
        } finally {
            page.destroy()
        }
    }

    override fun close() = doc.destroy()
}

/** Opens MuPDF documents from bytes. */
class MupdfDocumentFactory : DocumentFactory {
    override fun open(bytes: ByteArray, formatHint: String): Document =
        MupdfDocument(FitzDocument.openDocument(bytes, formatHint))

    override fun openFile(path: String, formatHint: String): Document =
        MupdfDocument(FitzDocument.openDocument(path))
}
