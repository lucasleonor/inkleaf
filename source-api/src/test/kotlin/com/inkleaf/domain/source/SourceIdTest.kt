package com.inkleaf.domain.source

import com.inkleaf.domain.model.SourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SourceIdTest {

    @Test
    fun `same input yields the same stable ID`() {
        val a = SourceId.of("My Komga", SourceKind.KOMGA, "https://nas.local:25600")
        val b = SourceId.of("My Komga", SourceKind.KOMGA, "https://nas.local:25600")
        assertEquals(a, b)
    }

    @Test
    fun `different input yields a different ID`() {
        val a = SourceId.of("My Komga", SourceKind.KOMGA, "https://nas.local:25600")
        val b = SourceId.of("My Komga", SourceKind.KOMGA, "https://other.local:25600")
        assertNotEquals(a, b)
    }

    @Test
    fun `ID is never negative (sign bit cleared)`() {
        val id = SourceId.of("x", SourceKind.PLUGIN, "y")
        assertTrue(id >= 0L)
    }

    @Test
    fun `local source has reserved ID 0`() {
        assertEquals(0L, SourceId.LOCAL)
    }
}
