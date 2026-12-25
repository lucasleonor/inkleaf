package com.inkleaf.app.data.coil

import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.inkleaf.app.data.LocalCoverRenderer
import com.inkleaf.data.cover.SourceCoverCache
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SourceManager
import okio.Buffer

/**
 * Pure, testable Core-Logic: loads the Cover-Bytes over the Sources-Seam. Triggers the Source
 * out the [SourceManager] on and calls [BrowsableSource.coverBytes]  -  the UI must no
 * sources-specific Thumbnail-URL or Auth-Header know.
 */
suspend fun loadCoverBytes(model: SourceCover, sources: SourceManager): ByteArray {
    val source = sources.get(model.sourceId) as? BrowsableSource
        ?: error("Source ${model.sourceId} not registered")
    return source.coverBytes(model.remoteId, isSeriesCover = model.isSeries)
}

/**
 * Coil-2-[Fetcher], the a [SourceCover] over the Sources-Seam (Seam A) in Bytes resolves,
 * analog to [SourcePageFetcher] for Pages. Holds Cover-Load sources-agnostic.
 */
class SourceCoverFetcher(
    private val model: SourceCover,
    private val options: Options,
    private val sources: SourceManager,
    private val localCover: LocalCoverRenderer,
    private val coverCache: SourceCoverCache,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        // Primary: the source's own cover bytes (Komga thumbnail, CBZ first image, …) while online.
        val primary = runCatching { loadCoverBytes(model, sources) }.getOrDefault(ByteArray(0))
        val bytes = if (primary.isNotEmpty()) {
            // Write-through: persist every cover seen online so it survives offline (covers never go blank).
            coverCache.putIfAbsent(model.sourceId, model.remoteId, model.isSeries, primary)
            primary
        } else {
            // Offline / no source cover. Prefer the cached source thumbnail (instant bytes, the cover the
            // user saw online  -  prewarmed at download or collection sync) over rendering the downloaded
            // file (slow on the first view, and app-renderable only for PDF/CBR); fall back to that render
            // for works whose source cover what never cached, else nothing.
            coverCache.get(model.sourceId, model.remoteId, model.isSeries)
                ?: localCover.render(model)
                ?: primary
        }
        return SourceResult(
            source = ImageSource(
                source = Buffer().apply { write(bytes) },
                context = options.context,
            ),
            mimeType = null,
            dataSource = DataSource.NETWORK,
        )
    }

    /** Coil-Component: generates for each [SourceCover] a [SourceCoverFetcher]. */
    class Factory(
        private val sources: SourceManager,
        private val localCover: LocalCoverRenderer,
        private val coverCache: SourceCoverCache,
    ) : Fetcher.Factory<SourceCover> {
        override fun create(data: SourceCover, options: Options, imageLoader: ImageLoader): Fetcher =
            SourceCoverFetcher(data, options, sources, localCover, coverCache)
    }
}
