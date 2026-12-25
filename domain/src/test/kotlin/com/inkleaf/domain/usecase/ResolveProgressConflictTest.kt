package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.ReadProgress
import kotlin.test.Test
import kotlin.test.assertSame

class ResolveProgressConflictTest {

    private val resolve = ResolveProgressConflict()
    private fun progress(page: Int, updatedAt: Long, dirty: Boolean = false) =
        ReadProgress(bookId = 1, page = page, totalPages = 100, dirty = dirty, updatedAt = updatedAt)

    @Test
    fun `newest state wins — local newer`() {
        val local = progress(page = 50, updatedAt = 2000)
        val remote = progress(page = 30, updatedAt = 1000)
        assertSame(local, resolve(local, remote))
    }

    @Test
    fun `newest state wins — remote newer`() {
        val local = progress(page = 50, updatedAt = 1000)
        val remote = progress(page = 70, updatedAt = 3000)
        assertSame(remote, resolve(local, remote))
    }

    @Test
    fun `missing remote state — local wins`() {
        val local = progress(page = 50, updatedAt = 1000)
        assertSame(local, resolve(local, null))
    }

    @Test
    fun `same timestamp — local state wins`() {
        val local = progress(page = 50, updatedAt = 1000, dirty = true)
        val remote = progress(page = 40, updatedAt = 1000)
        assertSame(local, resolve(local, remote))
    }
}
