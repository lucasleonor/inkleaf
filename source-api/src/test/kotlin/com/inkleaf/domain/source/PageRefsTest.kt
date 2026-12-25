package com.inkleaf.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals

class PageRefsTest {
    @Test fun `buildPageRefs creates 1-based pageNumbers and 0-based indices`() {
        val refs = buildPageRefs(bookRemoteId = "b1", pageCount = 3)
        assertEquals(3, refs.size)
        assertEquals(PageRef(index = 0, bookRemoteId = "b1", pageNumber = 1, url = ""), refs[0])
        assertEquals(PageRef(index = 2, bookRemoteId = "b1", pageNumber = 3, url = ""), refs[2])
    }

    @Test fun `buildPageRefs with 0 pages is empty`() {
        assertEquals(emptyList(), buildPageRefs("b1", 0))
    }
}
