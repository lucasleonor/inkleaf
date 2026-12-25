package com.inkleaf.data.repository

import com.inkleaf.domain.model.ShelfSource
import kotlin.test.Test
import kotlin.test.assertEquals

class RoomShelfRepositoryEncodingTest {

    @Test
    fun `encode and decode are inverse for multiple sources with containers`() {
        val sources = listOf(
            ShelfSource(sourceId = 11L, containerIds = listOf("L1", "L2")),
            ShelfSource(sourceId = 22L, containerIds = emptyList()),
        )
        val encoded = ShelfSourceCodec.encode(sources)
        assertEquals(sources, ShelfSourceCodec.decode(encoded))
    }

    @Test
    fun `decode tolerates empty string`() {
        assertEquals(emptyList(), ShelfSourceCodec.decode(""))
    }

    @Test
    fun `decode of the migration form whole-source yields empty containers`() {
        // MIGRATION_5_6 converts old "11,22" to "11=|22="
        assertEquals(
            listOf(ShelfSource(11L, emptyList()), ShelfSource(22L, emptyList())),
            ShelfSourceCodec.decode("11=|22="),
        )
    }
}
