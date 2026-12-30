package com.inkleaf.data.db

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
 * One-time carry-over of the Room database file `komga-reader.db` (plus existing `-wal`/`-shm`/`-journal`
 * sidecars) to `inkleaf.db*`, guarded by the `inkleaf.db.migrated` marker. Pure `java.io.File` based,
 * so it runs on the JVM in a temp dir. Delegates to [LegacyFileMigration].
 */
class LegacyDbFileMigrationTest {

    @TempDir
    lateinit var databasesDir: File

    private val sut = LegacyDbFileMigration

    private val legacyDb get() = File(databasesDir, LEGACY_DB_NAME)
    private val newDb get() = File(databasesDir, NEW_DB_NAME)
    private val marker get() = File(databasesDir, MARKER_NAME)

    private fun legacySidecar(suffix: String) = File(databasesDir, LEGACY_DB_NAME + suffix)
    private fun newSidecar(suffix: String) = File(databasesDir, NEW_DB_NAME + suffix)

    @Test
    fun `should return NotNeeded and create nothing when neither new nor legacy db exists`() {
        // When
        val result = sut.migrate(databasesDir)
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertTrue(databasesDir.list().isNullOrEmpty())
    }

    @Test
    fun `should treat a missing databases directory as a no-op`() {
        // Given
        val missingDir = File(databasesDir, "databases")
        // When
        val result = sut.migrate(missingDir)
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertFalse(missingDir.exists())
    }

    @Test
    fun `should return NotNeeded when only the new db exists (steady state after a migration)`() {
        // Given
        newDb.writeBytes(randomContent())
        // When
        val result = sut.migrate(databasesDir)
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertEquals(listOf(NEW_DB_NAME), databasesDir.list()?.toList())
    }

    @Test
    fun `should copy legacy db and all existing sidecars to the new names, write the marker, then delete the legacy files`() {
        // Given
        val dbContent = randomContent()
        legacyDb.writeBytes(dbContent)
        val sidecarContents = SIDECAR_SUFFIXES.associateWith { suffix ->
            val bytes = randomContent()
            legacySidecar(suffix).writeBytes(bytes)
            bytes
        }
        // When
        val result = sut.migrate(databasesDir)
        // Then
        assertEquals(MigrationResult.Migrated, result)
        assertTrue(newDb.isFile)
        assertContentEquals(dbContent, newDb.readBytes())
        sidecarContents.forEach { (suffix, bytes) ->
            assertContentEquals(bytes, newSidecar(suffix).readBytes())
        }
        assertTrue(marker.isFile)
        // Legacy files deleted once the marker is written
        assertFalse(legacyDb.exists())
        SIDECAR_SUFFIXES.forEach { suffix -> assertFalse(legacySidecar(suffix).exists()) }
    }

    @Test
    fun `should copy only the main legacy db when no sidecars exist`() {
        // Given
        val dbContent = randomContent()
        legacyDb.writeBytes(dbContent)
        // When
        val result = sut.migrate(databasesDir)
        // Then
        assertEquals(MigrationResult.Migrated, result)
        assertContentEquals(dbContent, newDb.readBytes())
        SIDECAR_SUFFIXES.forEach { suffix -> assertFalse(newSidecar(suffix).exists()) }
        assertTrue(marker.isFile)
        assertFalse(legacyDb.exists())
    }

    @Test
    fun `should return NotNeeded and touch nothing when the marker already exists (idempotent second run)`() {
        // Given — a completed migration: new db, marker, and leftover legacy db
        val newContent = randomContent()
        val legacyContent = randomContent()
        newDb.writeBytes(newContent)
        legacyDb.writeBytes(legacyContent)
        marker.writeBytes(byteArrayOf(1))
        // When
        val result = sut.migrate(databasesDir)
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertContentEquals(newContent, newDb.readBytes())
        assertContentEquals(legacyContent, legacyDb.readBytes())
        assertTrue(marker.isFile)
    }

    @Test
    fun `should overwrite the new db when both dbs exist without the marker (interrupted previous run)`() {
        // Given
        newDb.writeBytes(randomContent())
        val legacyContent = randomContent()
        legacyDb.writeBytes(legacyContent)
        // When
        val result = sut.migrate(databasesDir)
        // Then
        assertEquals(MigrationResult.Migrated, result)
        assertContentEquals(legacyContent, newDb.readBytes())
        assertTrue(marker.isFile)
        assertFalse(legacyDb.exists())
    }

    @Test
    fun `should return Failed and keep the legacy files when the copy fails`() {
        // Given — an unreadable legacy file makes the copy fail (tests run as non-root)
        legacyDb.writeBytes(randomContent())
        legacyDb.setReadable(false)
        try {
            // When
            val result = sut.migrate(databasesDir)
            // Then
            val failure = assertIs<MigrationResult.Failed>(result)
            assertTrue(failure.reason.isNotBlank())
            assertTrue(legacyDb.exists())
            assertFalse(newDb.exists())
            assertFalse(marker.exists())
        } finally {
            legacyDb.setReadable(true)
        }
    }

    private fun randomContent(): ByteArray = Random.nextBytes(ByteArray(Random.nextInt(16, 4096)))

    private companion object {
        const val LEGACY_DB_NAME = "komga-reader.db"
        const val NEW_DB_NAME = "inkleaf.db"
        const val MARKER_NAME = "inkleaf.db.migrated"
        val SIDECAR_SUFFIXES = listOf("-wal", "-shm", "-journal")
    }
}
