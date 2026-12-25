package com.inkleaf.domain.source

import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.SourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

private class FakeBrowsable : BrowsableSource {
    override val id = 1L
    override val name = "f"
    override val kind = SourceKind.PLUGIN

    override suspend fun browse(page: Int, filter: SourceFilter) = PagedResult<Series>(emptyList(), false)
    override suspend fun search(query: String, page: Int) = PagedResult<Series>(emptyList(), false)
    override suspend fun books(seriesRemoteId: String) = emptyList<Book>()
    override suspend fun seriesDetail(seriesRemoteId: String): Series? = null
    override suspend fun pages(bookRemoteId: String) = buildPageRefs(bookRemoteId, 2)
    override suspend fun openPage(ref: PageRef) = byteArrayOf(ref.pageNumber.toByte())
    override suspend fun downloadFile(bookRemoteId: String, onProgress: (Long, Long) -> Unit) =
        "epub:$bookRemoteId".toByteArray()
    override suspend fun seriesIdOf(bookRemoteId: String) = "s-$bookRemoteId"
    override suspend fun coverBytes(remoteId: String, isSeriesCover: Boolean) =
        "cover:$remoteId:${if (isSeriesCover) "series" else "book"}".toByteArray()
}

class BrowsableSourceContractTest {
    @Test
    fun `downloadFile and seriesIdOf satisfiable via the interface`() = runTest {
        val s: BrowsableSource = FakeBrowsable()
        assertEquals("epub:b1", String(s.downloadFile("b1")))
        assertEquals("s-b1", s.seriesIdOf("b1"))
    }

    @Test
    fun `coverBytes provides series and book covers via the interface`() = runTest {
        val s: BrowsableSource = FakeBrowsable()
        assertEquals("cover:s1:series", String(s.coverBytes("s1", isSeriesCover = true)))
        assertEquals("cover:b1:book", String(s.coverBytes("b1", isSeriesCover = false)))
    }
}
