package com.inkleaf.app.ui.reader

import com.inkleaf.app.data.ActiveSource
import com.inkleaf.data.download.LocalBookBytes
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.source.SyncingSource
import com.inkleaf.domain.usecase.NovelProgressMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Loads the raw EPUB-Bytes a Book over **same** Mechanism how the
 * paged Reader: first the local Download (offline-first), otherwise the Stream
 * from the active Source. Centralized the Byte-Fetch, so the Novel-Reader
 * no own Fetch invents (see `source-extensibility`).
 *
 * Sources-agnostic over [ActiveSource]: no Know over Komga, works for
 * each [com.inkleaf.domain.source.BrowsableSource] (OPDS, Plugin, …).
 */
class EpubBytesLoader @Inject constructor(
    private val active: ActiveSource,
    private val downloadRepository: DownloadRepository,
    private val localBookBytes: LocalBookBytes,
    private val novelProgressMapper: NovelProgressMapper,
) {

    /**
     * Pushes the coarse Reading [fraction] as Percent to Source [sourceId]  -  over
     * **same** `pushProgress`-Path how the other Reader (no paralleler Sync-Way).
     * Best-effort: fails the Push (offline) or can the Source no Progress
     * sync, remains the local `novel_progress`-Entry `dirty`. There `true` back, if
     * the Push got (Caller may then `markSynced`).
     */
    suspend fun pushNovelFraction(bookId: String, sourceId: Long, fraction: Float): Boolean = withContext(Dispatchers.IO) {
        val source = active.get(sourceId) as? SyncingSource ?: return@withContext false
        runCatching {
            source.pushProgress(bookId, novelProgressMapper.toReadProgress(fraction))
        }.isSuccess
    }

    /** Roh-Bytes the Book [bookId]; local Download preferred, except [forceStream]. */
    suspend fun load(bookId: String, sourceId: Long, forceStream: Boolean): ByteArray = withContext(Dispatchers.IO) {
        if (!forceStream) {
            downloadRepository.get(bookId)?.let { local ->
                return@withContext localBookBytes.bytesOf(local)
            }
        }
        active.get(sourceId)?.downloadFile(bookId)
            ?: error("No Server connected.")
    }

    /**
     * Server-Reading as relative Position (0.0..1.0)  -  best-effort, offline 0.
     * In Reflow-Layout depends on the viewport, therefore becomes the Start
     * over the Reading instead a Page defines.
     */
    suspend fun startProgressFraction(bookId: String, sourceId: Long): Float = withContext(Dispatchers.IO) {
        runCatching {
            val source = active.get(sourceId) as? SyncingSource ?: return@runCatching 0f
            val progress = source.pullProgress(bookId) ?: return@runCatching 0f
            if (progress.totalPages <= 1) 0f
            else ((progress.page - 1).toFloat() / (progress.totalPages - 1)).coerceIn(0f, 1f)
        }.getOrDefault(0f)
    }
}
