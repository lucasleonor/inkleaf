package com.inkleaf.data.security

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
 * Pure file-copy part of the secrets-prefs rename:
 * `shared_prefs/komga-reader-secrets.xml` → `shared_prefs/inkleaf-secrets.xml`
 * (copy → marker; on failure the legacy file is kept and the failure is reported).
 * Delegates to [LegacyFileMigration].
 */
class LegacySecretsPrefsMigrationTest {

    @TempDir
    lateinit var sharedPrefsDir: File

    private val sut = LegacySecretsPrefsMigration

    private val legacyFile get() = File(sharedPrefsDir, LEGACY_FILE_NAME)
    private val newFile get() = File(sharedPrefsDir, NEW_FILE_NAME)
    private val marker get() = File(sharedPrefsDir, MARKER_NAME)

    @Test
    fun `should do nothing when the legacy secrets file is absent`() {
        // When
        val result = sut.migrate(sharedPrefsDir)
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertFalse(newFile.exists())
        assertTrue(sharedPrefsDir.list().isNullOrEmpty())
    }

    @Test
    fun `should treat a missing shared_prefs directory as a no-op`() {
        // Given
        val missingDir = File(sharedPrefsDir, "shared_prefs")
        // When
        val result = sut.migrate(missingDir)
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertFalse(missingDir.exists())
    }

    @Test
    fun `should leave the new secrets file untouched when the legacy file is absent`() {
        // Given
        val newContent = randomContent()
        newFile.writeBytes(newContent)
        // When
        val result = sut.migrate(sharedPrefsDir)
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertContentEquals(newContent, newFile.readBytes())
    }

    @Test
    fun `should copy the legacy secrets file to the new name, write the marker, then delete the legacy file`() {
        // Given
        val legacyContent = randomContent()
        legacyFile.writeBytes(legacyContent)
        // When
        val result = sut.migrate(sharedPrefsDir)
        // Then
        assertEquals(MigrationResult.Migrated, result)
        assertTrue(newFile.isFile)
        assertContentEquals(legacyContent, newFile.readBytes())
        assertTrue(marker.isFile)
        assertFalse(legacyFile.exists())
    }

    @Test
    fun `should return NotNeeded and touch nothing on a second run when the marker exists`() {
        // Given — a completed migration: new file, marker, and leftover legacy file
        val newContent = randomContent()
        val legacyContent = randomContent()
        legacyFile.writeBytes(legacyContent)
        newFile.writeBytes(newContent)
        marker.writeBytes(byteArrayOf(1))
        // When
        val result = sut.migrate(sharedPrefsDir)
        // Then
        assertEquals(MigrationResult.NotNeeded, result)
        assertContentEquals(newContent, newFile.readBytes())
        assertContentEquals(legacyContent, legacyFile.readBytes())
    }

    @Test
    fun `should overwrite the new file when both files exist without the marker (interrupted previous run)`() {
        // Given
        newFile.writeBytes(randomContent())
        val legacyContent = randomContent()
        legacyFile.writeBytes(legacyContent)
        // When
        val result = sut.migrate(sharedPrefsDir)
        // Then
        assertEquals(MigrationResult.Migrated, result)
        assertContentEquals(legacyContent, newFile.readBytes())
        assertTrue(marker.isFile)
        assertFalse(legacyFile.exists())
    }

    @Test
    fun `should keep the legacy file and report failure when the copy fails`() {
        // Given
        legacyFile.writeBytes(randomContent())
        legacyFile.setReadable(false)
        try {
            // When
            val result = sut.migrate(sharedPrefsDir)
            // Then
            val failure = assertIs<MigrationResult.Failed>(result)
            assertTrue(failure.reason.isNotBlank())
            assertTrue(legacyFile.exists())
            assertFalse(newFile.exists())
            assertFalse(marker.exists())
        } finally {
            legacyFile.setReadable(true)
        }
    }

    private fun randomContent(): ByteArray = Random.nextBytes(ByteArray(512))

    private companion object {
        const val LEGACY_FILE_NAME = "komga-reader-secrets.xml"
        const val NEW_FILE_NAME = "inkleaf-secrets.xml"
        const val MARKER_NAME = "inkleaf-secrets.xml.migrated"
    }
}
