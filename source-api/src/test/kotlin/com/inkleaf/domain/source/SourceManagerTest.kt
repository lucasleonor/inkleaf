package com.inkleaf.domain.source

import com.inkleaf.domain.model.SourceKind
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeSource(
    override val id: Long,
    override val name: String,
    override val kind: SourceKind = SourceKind.KOMGA,
) : MediaSource

class SourceManagerTest {

    @Test
    fun `get returns the registered source`() {
        val manager = SourceManager()
        val source = FakeSource(id = 42, name = "Komga")
        manager.register(source)
        assertEquals(source, manager.get(42))
    }

    @Test
    fun `get returns null for an unknown source`() {
        val manager = SourceManager()
        assertNull(manager.get(99))
    }

    @Test
    fun `getOrStub returns a stub for a missing source instead of null`() {
        val manager = SourceManager()
        val stub = manager.getOrStub(id = 7, name = "Gone")
        assertTrue(stub is StubSource)
        assertEquals(7, stub.id)
        assertEquals("Gone", stub.name)
    }

    @Test
    fun `sources flow emits after registration`() = runTest {
        val manager = SourceManager()
        manager.sources.test {
            assertEquals(emptyMap(), awaitItem())
            manager.register(FakeSource(id = 1, name = "A"))
            assertEquals(setOf(1L), awaitItem().keys)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
