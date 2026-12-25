package com.inkleaf.source.komga

import com.inkleaf.source.komga.dto.CollectionDto
import com.inkleaf.source.komga.dto.ReadListDto
import kotlin.test.Test
import kotlin.test.assertEquals

class KomgaMapperCollectionTest {
    private val mapper = KomgaMapper(sourceId = 0L, baseUrl = "")

    @Test fun `parseIsoUtcMillis reads Zulu time as UTC`() {
        // 2024-01-15T10:30:00Z = 1705314600000
        assertEquals(1705314600000L, mapper.parseIsoUtcMillis("2024-01-15T10:30:00Z"))
    }

    @Test fun `parseIsoUtcMillis without offset is interpreted as UTC`() {
        // Komga often sends it without a zone — must be GMT/UTC, not the local zone.
        assertEquals(1705314600000L, mapper.parseIsoUtcMillis("2024-01-15T10:30:00"))
    }

    @Test fun `parseIsoUtcMillis with offset converts back to UTC`() {
        // 12:30 +02:00 == 10:30 UTC == 1705314600000
        assertEquals(1705314600000L, mapper.parseIsoUtcMillis("2024-01-15T12:30:00+02:00"))
    }

    @Test fun `parseIsoUtcMillis with empty input returns 0`() {
        assertEquals(0L, mapper.parseIsoUtcMillis(""))
    }

    @Test fun `toRemoteCollection maps lastModifiedDate as updatedAt`() {
        val dto = CollectionDto(id = "c1", name = "X", seriesIds = listOf("s1"), lastModifiedDate = "2024-01-15T10:30:00Z")
        val rc = mapper.toRemoteCollection(dto)
        assertEquals("c1", rc.remoteId)
        assertEquals(listOf("s1"), rc.memberRemoteIds)
        assertEquals(1705314600000L, rc.updatedAt)
    }

    @Test fun `toRemoteCollection for ReadList maps updatedAt`() {
        val dto = ReadListDto(id = "r1", name = "Y", bookIds = listOf("b1"), lastModifiedDate = "2024-01-15T10:30:00Z")
        val rc = mapper.toRemoteCollection(dto)
        assertEquals("r1", rc.remoteId)
        assertEquals(listOf("b1"), rc.memberRemoteIds)
        assertEquals(1705314600000L, rc.updatedAt)
    }
}
