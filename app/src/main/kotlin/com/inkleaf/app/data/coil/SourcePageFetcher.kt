package com.inkleaf.app.data.coil

import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.PageRef
import com.inkleaf.domain.source.SourceManager
import okio.Buffer

/**
 * Pure, testable Core-Logic: loads the Bytes a Page over the Sources-Seam.
 * Triggers the Source out the [SourceManager] based the [SourceImage.sourceId] on and
 * calls [BrowsableSource.openPage]  -  no UI-Code must URLs or Auth-Header know.
 */
suspend fun loadPageBytes(model: SourceImage, sources: SourceManager): ByteArray {
    val source = sources.get(model.sourceId) as? BrowsableSource
        ?: error("Source ${model.sourceId} not registered")
    return source.openPage(
        PageRef(
            index = model.pageNumber - 1,
            bookRemoteId = model.bookRemoteId,
            pageNumber = model.pageNumber,
            url = "",
        ),
    )
}

/**
 * Coil-2-[Fetcher], the a [SourceImage] over the Sources-Seam (Seam A) in Bytes
 * resolves, instead a source-specific URL + auth header to Coil to reach.
 * The Byte-Resolution stuck in the pure [loadPageBytes]; [fetch] envelops they only
 * with the Coil-Packaging.
 */
class SourcePageFetcher(
    private val model: SourceImage,
    private val options: Options,
    private val sources: SourceManager,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val bytes = loadPageBytes(model, sources)
        return SourceResult(
            source = ImageSource(
                source = Buffer().apply { write(bytes) },
                context = options.context,
            ),
            mimeType = null,
            dataSource = DataSource.NETWORK,
        )
    }

    /** Coil-Component: generates for each [SourceImage] a [SourcePageFetcher]. */
    class Factory(private val sources: SourceManager) : Fetcher.Factory<SourceImage> {
        override fun create(data: SourceImage, options: Options, imageLoader: ImageLoader): Fetcher =
            SourcePageFetcher(data, options, sources)
    }
}
