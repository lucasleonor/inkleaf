package com.komgareader.data.render

import android.graphics.Bitmap
import com.komgareader.domain.render.Document
import com.komgareader.domain.render.DocumentFactory
import com.komgareader.domain.render.DocumentOpenException
import com.komgareader.domain.repository.DownloadRepository
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.source.SourceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renders pages of a **whole-file** document (downloaded book, local PDF/CBR, OPDS without PSE)
 * via the MuPDF [DocumentFactory], so the COMIC/WEBTOON/paged readers can show such books through
 * the same Coil page-model path as streamed sources (see `com.komgareader.app.data.coil.RenderedPageImage`).
 *
 * Holds **one open document at a time** (a reader reads one book): the first [prepare]/[render]
 * for a book opens + caches it; subsequent page renders reuse the same handle (no re-parsing the
 * whole file per page). Opening a different book evicts (closes) the previous one. All native
 * document access is serialized by a [Mutex] because MuPDF is not thread-safe and Coil fetches
 * several pages concurrently (prefetch).
 *
 * A local download is opened from its file path; otherwise the source's own `downloadFile`
 * (whole-file) provides the bytes. The owning `ReaderViewModel` calls [prepare] once to
 * learn the page count, then Coil drives [render] per visible page.
 *
 * Lives in `:data` (not `:app`): it depends only on the domain render/repository/source interfaces
 * plus the `:data` `LocalBookBytes`, so it is orchestration, not UI wiring — moved here to keep
 * `app/data` the thin wiring layer (R3, following the `LocalCoverStore`/`ContentTypeDetector` moves).
 */
@Singleton
class RenderedPageStore @Inject constructor(
    private val documentFactory: DocumentFactory,
    private val downloads: DownloadRepository,
    private val sources: SourceManager,
) {
    private val mutex = Mutex()
    private var openKey: String? = null
    private var openDoc: Document? = null

    private fun key(sourceId: Long, bookRemoteId: String) = "$sourceId/$bookRemoteId"

    /** Opens (and caches) the document for this book and returns its page count. */
    suspend fun prepare(sourceId: Long, bookRemoteId: String, ext: String): Int =
        withContext(Dispatchers.IO) { mutex.withLock { document(sourceId, bookRemoteId, ext).pageCount() } }

    /** Renders page [index] (0-based) of the cached document to an ARGB bitmap. */
    suspend fun render(sourceId: Long, bookRemoteId: String, index: Int, ext: String): Bitmap =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val doc = document(sourceId, bookRemoteId, ext)
                // Cap zoom: full 2x resolution produces >200MB bitmaps on large pages
                // (OOM in spread mode, #1). Goal: longest edge <= MAX_RENDER_PX.
                val size = doc.pageSize(index)
                val maxDim = maxOf(size.width, size.height).coerceAtLeast(1)
                val zoom = minOf(2f, MAX_RENDER_PX.toFloat() / maxDim)
                val rendered = doc.renderPage(index, zoom = zoom, rotation = 0)
                Bitmap.createBitmap(rendered.pixels, rendered.width, rendered.height, Bitmap.Config.ARGB_8888)
            }
        }

    /** Closes the cached document if it belongs to this book (reader teardown). Idempotent. */
    suspend fun release(sourceId: Long, bookRemoteId: String) = mutex.withLock {
        if (openKey == key(sourceId, bookRemoteId)) {
            openDoc?.close()
            openDoc = null
            openKey = null
        }
    }

    private suspend fun document(sourceId: Long, bookRemoteId: String, ext: String): Document {
        val k = key(sourceId, bookRemoteId)
        openDoc?.let { if (openKey == k) return it }
        openDoc?.close()
        openDoc = null
        openKey = null
        val opened = openDocument(sourceId, bookRemoteId, ext)
        openDoc = opened
        openKey = k
        return opened
    }

    /**
     * Opens the document for a book: a local download is opened from its file path (no whole-file
     * heap copy); if that file is gone, we fall back to the source's whole-file download. An
     * unreadable/corrupt file throws [DocumentOpenException] (→ "file could not be loaded").
     * Fetch errors from the source (e.g. HTTP 404) propagate unwrapped so `uiErrorOf` can map them.
     */
    private suspend fun openDocument(sourceId: Long, bookRemoteId: String, ext: String): Document {
        val download = downloads.get(bookRemoteId)
        if (download != null) {
            val file = File(download.localPath)
            if (file.exists()) {
                return runCatching { documentFactory.openFile(file.absolutePath, ext) }
                    .getOrElse { throw DocumentOpenException("Book file could not be loaded: ${file.absolutePath}", it) }
            }
            // Local file deleted externally → fall back to the source's whole-file download.
        }
        val bytes = sourceBytes(sourceId, bookRemoteId)
        return runCatching { documentFactory.open(bytes, ext) }
            .getOrElse { throw DocumentOpenException("Book file could not be loaded from source $sourceId/$bookRemoteId", it) }
    }

    private suspend fun sourceBytes(sourceId: Long, bookRemoteId: String): ByteArray {
        val source = sources.get(sourceId) as? BrowsableSource
            ?: error("Source $sourceId not registered for whole-file render")
        return source.downloadFile(bookRemoteId)
    }

    private companion object {
        /** Longest edge of a rendered page in px — prevents OOM on large PDFs (#1). */
        const val MAX_RENDER_PX = 2048
    }
}
