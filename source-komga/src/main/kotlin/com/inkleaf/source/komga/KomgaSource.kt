package com.inkleaf.source.komga

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.CollectionSyncSource
import com.inkleaf.domain.source.ContainerSource
import com.inkleaf.domain.source.PageRef
import com.inkleaf.domain.source.PagedResult
import com.inkleaf.domain.model.RemoteCollection
import com.inkleaf.domain.source.SourceContainer
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.domain.source.SourceId
import com.inkleaf.domain.source.SyncingSource
import com.inkleaf.source.komga.dto.CollectionCreationDto
import com.inkleaf.source.komga.dto.CollectionUpdateDto
import com.inkleaf.source.komga.dto.ReadListCreationDto
import com.inkleaf.source.komga.dto.ReadListUpdateDto
import com.inkleaf.source.komga.dto.ReadProgressUpdateDto
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit

private const val PAGE_SIZE = 50

/**
 * Komga backend behind the domain seams. Browsing/reading via [BrowsableSource],
 * progress sync via [SyncingSource]. HTTP via Retrofit/OkHttp, mapping via
 * [KomgaMapper]. Assembled via [KomgaSourceFactory].
 */
class KomgaSource internal constructor(
    override val id: Long,
    override val name: String,
    private val api: KomgaApi,
    private val mapper: KomgaMapper,
) : BrowsableSource, SyncingSource, ContainerSource, CollectionSyncSource {

    override val kind: SourceKind = SourceKind.KOMGA

    override suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series> {
        val libraryIds = filter.containerIds.ifEmpty { null }
        val response = api.listSeries(page = page, size = PAGE_SIZE, libraryIds = libraryIds)
        return PagedResult(response.content.map(mapper::toSeries), hasNextPage = !response.last)
    }

    override suspend fun listContainers(): List<SourceContainer> =
        api.listLibraries().map { SourceContainer(id = it.id, name = it.name) }

    override suspend fun search(query: String, page: Int): PagedResult<Series> {
        val response = api.listSeries(page = page, size = PAGE_SIZE, search = query)
        return PagedResult(response.content.map(mapper::toSeries), hasNextPage = !response.last)
    }

    override suspend fun seriesDetail(seriesRemoteId: String): Series =
        mapper.toSeries(api.getSeries(seriesRemoteId))

    override suspend fun books(seriesRemoteId: String): List<Book> {
        val response = api.listBooks(seriesRemoteId)
        check(response.last) {
            "Komga returned paginated books despite unpaged=true for series $seriesRemoteId"
        }
        return response.content.map(mapper::toBook)
    }

    override suspend fun pages(bookRemoteId: String): List<PageRef> =
        mapper.toPageRefs(bookRemoteId, api.listPages(bookRemoteId))

    override suspend fun openPage(ref: PageRef): ByteArray =
        api.getPage(ref.bookRemoteId, ref.pageNumber).bytes()

    override suspend fun coverBytes(remoteId: String, isSeriesCover: Boolean): ByteArray =
        if (isSeriesCover) api.getSeriesThumbnail(remoteId).bytes()
        else api.getBookThumbnail(remoteId).bytes()

    /**
     * Loads the whole book file. [onProgress] reports `(read bytes, total bytes)`
     * continuously during the stream — total bytes is `-1` when the server does not
     * send a Content-Length. Plain callers without a callback get the bytes unchanged.
     */
    override suspend fun downloadFile(
        bookRemoteId: String,
        onProgress: (read: Long, total: Long) -> Unit,
    ): ByteArray {
        val body = api.getFile(bookRemoteId)
        val total = body.contentLength()
        val sink = java.io.ByteArrayOutputStream(if (total > 0) total.toInt() else 32 * 1024)
        body.byteStream().use { input ->
            val chunk = ByteArray(64 * 1024)
            var read = input.read(chunk)
            var sum = 0L
            while (read >= 0) {
                sink.write(chunk, 0, read)
                sum += read
                onProgress(sum, total)
                read = input.read(chunk)
            }
        }
        return sink.toByteArray()
    }

    /**
     * Memory-safe download path: streams the response body straight into [out] in 64 KB chunks, never
     * buffering the whole file (unlike [downloadFile], which holds it in a [java.io.ByteArrayOutputStream]
     * and copies it again on `toByteArray()` — the source of the download `OutOfMemoryError` on the small
     * E-Ink heap when several volumes download at once).
     */
    override suspend fun downloadTo(
        bookRemoteId: String,
        out: java.io.OutputStream,
        onProgress: (read: Long, total: Long) -> Unit,
    ) {
        val body = api.getFile(bookRemoteId)
        val total = body.contentLength()
        body.byteStream().use { input ->
            val chunk = ByteArray(64 * 1024)
            var read = input.read(chunk)
            var sum = 0L
            while (read >= 0) {
                out.write(chunk, 0, read)
                sum += read
                onProgress(sum, total)
                read = input.read(chunk)
            }
        }
    }

    override suspend fun seriesIdOf(bookRemoteId: String): String =
        api.getBook(bookRemoteId).seriesId

    override suspend fun pushProgress(bookRemoteId: String, progress: ReadProgress) {
        api.updateProgress(bookRemoteId, ReadProgressUpdateDto(progress.page, progress.completed))
    }

    override suspend fun pullProgress(bookRemoteId: String): ReadProgress? {
        val book = api.getBook(bookRemoteId)
        // localBookId/updatedAt are still unknown on a pure pull → persistence (plan 1.4) fills them in.
        return mapper.toReadProgress(book, localBookId = 0L, updatedAt = 0L)
    }

    override suspend fun setRead(bookRemoteId: String, read: Boolean, pageCount: Int) {
        if (read) {
            // Komga marks "read" via completed=true on the last page.
            api.updateProgress(bookRemoteId, ReadProgressUpdateDto(page = pageCount.coerceAtLeast(1), completed = true))
        } else {
            api.deleteProgress(bookRemoteId)
        }
    }

    override suspend fun canWriteCollections(): Boolean =
        runCatching { api.getMe().roles.contains("ADMIN") }.getOrDefault(false)

    override suspend fun listCollections(kind: CollectionKind): List<RemoteCollection> = when (kind) {
        CollectionKind.SERIES -> api.listCollections().content.map(mapper::toRemoteCollection)
        CollectionKind.BOOK -> api.listReadLists().content.map(mapper::toRemoteCollection)
    }

    override suspend fun createCollection(kind: CollectionKind, name: String, memberRemoteIds: List<String>): RemoteCollection =
        when (kind) {
            CollectionKind.SERIES ->
                mapper.toRemoteCollection(api.createCollection(CollectionCreationDto(name = name, seriesIds = memberRemoteIds)))
            CollectionKind.BOOK ->
                mapper.toRemoteCollection(api.createReadList(ReadListCreationDto(name = name, bookIds = memberRemoteIds)))
        }

    override suspend fun updateCollection(kind: CollectionKind, remoteId: String, name: String, memberRemoteIds: List<String>) {
        when (kind) {
            CollectionKind.SERIES -> api.updateCollection(remoteId, CollectionUpdateDto(name = name, seriesIds = memberRemoteIds))
            CollectionKind.BOOK -> api.updateReadList(remoteId, ReadListUpdateDto(name = name, bookIds = memberRemoteIds))
        }
    }

    override suspend fun deleteCollection(kind: CollectionKind, remoteId: String) {
        when (kind) {
            CollectionKind.SERIES -> api.deleteCollection(remoteId)
            CollectionKind.BOOK -> api.deleteReadList(remoteId)
        }
    }
}

/** Assembles a [KomgaSource] from connection data. */
object KomgaSourceFactory {

    // encodeDefaults: default values (e.g. `ordered = true`) MUST end up in the request body —
    // Komga requires `ordered` when creating collections/read lists (otherwise 400).
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * Creates a [KomgaSource].
     *
     * Authentication order:
     * 1. [apiKey] set → API key header (`X-API-Key`)
     * 2. [username] + [password] set → HTTP basic auth
     * 3. Otherwise → [IllegalArgumentException]
     */
    fun create(
        name: String,
        baseUrl: String,
        apiKey: String? = null,
        username: String? = null,
        password: String? = null,
    ): KomgaSource {
        val normalizedBase = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val authInterceptor = when {
            !apiKey.isNullOrBlank() -> ApiKeyInterceptor(apiKey)
            !username.isNullOrBlank() && !password.isNullOrBlank() -> BasicAuthInterceptor(username, password)
            else -> throw IllegalArgumentException("No auth: API key or username+password required")
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .build()
        val retrofit = Retrofit.Builder()
            .baseUrl(normalizedBase)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        val id = SourceId.of(name, SourceKind.KOMGA, normalizedBase)
        return KomgaSource(
            id = id,
            name = name,
            api = retrofit.create(KomgaApi::class.java),
            mapper = KomgaMapper(sourceId = id, baseUrl = normalizedBase),
        )
    }
}
