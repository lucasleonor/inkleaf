package com.inkleaf.data.legacy.migration

import com.inkleaf.data.legacy.migration.LegacyFileMigration.FilePair
import com.inkleaf.data.legacy.migration.LegacyFileMigration.MigrationResult
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

/**
 * Shared file-rename migration: copies legacy → new, writes a `.migrated` marker,
 * rolls back the new files on any failure. Pure `java.io.File` based (JVM temp dir).
 */
class LegacyFileMigrationTest {

    @TempDir
    lateinit var dir: File

    private val legacy get() = File(dir, "legacy.bin")
    private val new get() = File(dir, "new.bin")
    private val marker get() = File(dir, "new.bin.migrated")

    private fun pair(legacyName: String, newName: String) =
        FilePair(File(dir, legacyName), File(dir, newName))

    @Test
    fun `should return NotNeeded when the legacy file is absent`() {
        val result = LegacyFileMigration.migrate(pair("legacy.bin", "new.bin"))
        assertEquals(MigrationResult.NotNeeded, result)
        assertTrue(dir.list().isNullOrEmpty())
    }

    @Test
    fun `should return NotNeeded and touch nothing when the marker already exists (idempotent second run)`() {
        // Given — a completed migration: new file, marker, and leftover legacy file.
        // (Unreleased feature, so "marker + legacy present" cannot occur in the wild;
        // the marker alone decides.)
        val newContent = randomContent()
        val legacyContent = randomContent()
        legacy.writeBytes(legacyContent)
        new.writeBytes(newContent)
        marker.writeBytes(byteArrayOf(1))
        // When
        val result = LegacyFileMigration.migrate(pair("legacy.bin", "new.bin"))
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertContentEquals(newContent, new.readBytes())
        assertContentEquals(legacyContent, legacy.readBytes())
    }

    @Test
    fun `should copy main and supporting files, then write the marker`() {
        val mainContent = randomContent()
        val sidecarContent = randomContent()
        legacy.writeBytes(mainContent)
        val sidecar = File(dir, "legacy.bin-wal")
        sidecar.writeBytes(sidecarContent)

        val result = LegacyFileMigration.migrate(
            main = pair("legacy.bin", "new.bin"),
            supporting = listOf(pair("legacy.bin-wal", "new.bin-wal")),
        )

        assertEquals(MigrationResult.Migrated, result)
        assertContentEquals(mainContent, new.readBytes())
        assertContentEquals(sidecarContent, File(dir, "new.bin-wal").readBytes())
        assertTrue(marker.isFile)
        // Legacy files deleted after the marker was written
        assertFalse(legacy.exists())
        assertFalse(sidecar.exists())
    }

    @Test
    fun `should roll back the new files and return Failed when a supporting copy fails`() {
        legacy.writeBytes(randomContent())
        val sidecar = File(dir, "legacy.bin-wal")
        sidecar.writeBytes(randomContent())
        sidecar.setReadable(false)
        try {
            val result = LegacyFileMigration.migrate(
                main = pair("legacy.bin", "new.bin"),
                supporting = listOf(pair("legacy.bin-wal", "new.bin-wal")),
            )

            val failure = assertIs<MigrationResult.Failed>(result)
            assertTrue(failure.reason.isNotBlank())
            assertFalse(new.exists())
            assertFalse(File(dir, "new.bin-wal").exists())
            assertFalse(marker.exists())
            assertTrue(legacy.exists())
        } finally {
            sidecar.setReadable(true)
        }
    }

    @Test
    fun `should return Failed when the main copy fails`() {
        legacy.writeBytes(randomContent())
        legacy.setReadable(false)
        try {
            val result = LegacyFileMigration.migrate(pair("legacy.bin", "new.bin"))

            assertIs<MigrationResult.Failed>(result)
            assertFalse(new.exists())
            assertFalse(marker.exists())
            assertTrue(legacy.exists())
        } finally {
            legacy.setReadable(true)
        }
    }

    private fun randomContent(): ByteArray = Random.nextBytes(ByteArray(Random.nextInt(16, 4096)))
}
