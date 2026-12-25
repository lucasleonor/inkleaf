package com.inkleaf.data.download

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.DownloadedBook
import com.inkleaf.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the bytes of a locally downloaded book. Slim, Android-free abstraction
 * (DIP), so consumers like [com.inkleaf.app.ui.reader.EpubBytesLoader] can use the local
 * reading path and unit-test it without having to construct the Android-bound [DownloadManager].
 * [DownloadManager] is the only production implementation.
 */
interface LocalBookBytes {
    fun bytesOf(book: DownloadedBook): ByteArray
}

@Singleton
class DownloadManager @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val downloads: DownloadRepository,
    private val settings: SettingsRepository,
) : LocalBookBytes {
    private val resolver: ContentResolver get() = ctx.contentResolver

    /**
     * Streams the book file via [write] to the configured storage location and records the download in
     * the DB. [write] gets the target [OutputStream] and writes the bytes into it (typically
     * `source.downloadTo(id, out, onProgress)`) — **without** ever holding the file in RAM as a whole
     * (that prevented `OutOfMemoryError` with multiple/large downloads on the small E-Ink heap).
     *
     * If a SAF tree URI is set in the settings, the file is created there via DocumentFile
     * and the resulting content URI is saved. Otherwise it falls back to [filesDir]/downloads.
     * If [write] fails (e.g. network error in the middle of the stream), the partially written file is deleted.
     */
    suspend fun store(
        bookRemoteId: String,
        sourceId: Long,
        seriesRemoteId: String,
        format: String,
        totalPages: Int,
        title: String,
        seriesTitle: String = "",
        seriesCoverUrl: String? = null,
        number: String? = null,
        seriesSummary: String? = null,
        seriesStatus: String? = null,
        seriesGenres: List<String> = emptyList(),
        write: suspend (out: java.io.OutputStream) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val ext = format.lowercase()
        val fileName = "$bookRemoteId.$ext"
        val mimeType = mimeTypeFor(ext)

        val localPath: String = streamToStore(fileName, mimeType, write)
        Log.i(TAG, "Saved: $fileName → $localPath")

        downloads.put(
            DownloadedBook(
                bookRemoteId = bookRemoteId,
                sourceId = sourceId,
                seriesRemoteId = seriesRemoteId,
                title = title,
                format = format,
                localPath = localPath,
                totalPages = totalPages,
                seriesTitle = seriesTitle,
                seriesCoverUrl = seriesCoverUrl,
                number = number,
                seriesSummary = seriesSummary,
                seriesStatus = seriesStatus,
                seriesGenres = seriesGenres,
            ),
        )
    }

    private suspend fun streamToStore(
        fileName: String,
        mimeType: String,
        write: suspend (out: java.io.OutputStream) -> Unit,
    ): String {
        val treeDirUri = settings.downloadDir.firstOrNull()
        if (treeDirUri != null) {
            val treeDir = DocumentFile.fromTreeUri(ctx, Uri.parse(treeDirUri))
            checkNotNull(treeDir) { "SAF tree URI not reachable: $treeDirUri" }
            check(treeDir.canWrite()) { "No write access to $treeDirUri" }
            // Remove an existing file of the same name (overwrite semantics)
            treeDir.findFile(fileName)?.delete()
            val docFile = treeDir.createFile(mimeType, fileName)
                ?: error("File could not be created in the SAF folder: $fileName")
            try {
                resolver.openOutputStream(docFile.uri)?.use { write(it) }
                    ?: error("OutputStream for SAF URI could not be opened: ${docFile.uri}")
                check((docFile.length()) > 0L) { "Empty file downloaded: $fileName" }
            } catch (e: Throwable) {
                runCatching { docFile.delete() } // do not leave the partial file behind as a valid download
                throw e
            }
            return docFile.uri.toString()
        }

        // Fallback: interner App-Speicher
        val dir = File(ctx.filesDir, "downloads").apply { mkdirs() }
        val file = File(dir, fileName)
        try {
            file.outputStream().use { write(it) }
            check(file.length() > 0L) { "Empty file downloaded: $fileName" }
        } catch (e: Throwable) {
            runCatching { file.delete() }
            throw e
        }
        return file.absolutePath
    }

    /**
     * Liest die Bytes eines heruntergeladenen Buches.
     * Supports [localPath] both as a file path and as a `content://` URI.
     */
    fun readBytes(localPath: String): ByteArray = when {
        localPath.startsWith("content://") -> {
            resolver.openInputStream(Uri.parse(localPath))?.use { it.readBytes() }
                ?: error("InputStream for content URI not reachable: $localPath")
        }
        else -> File(localPath).readBytes()
    }

    /** Alias for ReaderViewModel compatibility. */
    override fun bytesOf(book: DownloadedBook): ByteArray = readBytes(book.localPath)

    suspend fun delete(bookRemoteId: String) = withContext(Dispatchers.IO) {
        downloads.get(bookRemoteId)?.let { deleteFile(it.localPath) }
        downloads.remove(bookRemoteId)
    }

    private fun deleteFile(localPath: String) {
        if (localPath.startsWith("content://")) {
            val docFile = DocumentFile.fromSingleUri(ctx, Uri.parse(localPath))
            docFile?.delete()
        } else {
            File(localPath).delete()
        }
    }

    private fun mimeTypeFor(ext: String): String = when (ext) {
        "cbz" -> "application/zip"
        "cbr" -> "application/x-cbr"
        "epub" -> "application/epub+zip"
        "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }

    private companion object {
        const val TAG = "DownloadManager"
    }
}
