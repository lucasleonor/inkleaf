package com.inkleaf.data.security

import java.io.File

object LegacySecretsPrefsMigration {

    sealed class MigrationResult {
        object NotNeeded : MigrationResult()
        object Migrated : MigrationResult()
        object AlreadyPresent : MigrationResult()
        data class Failed(val reason: String) : MigrationResult()
    }

    private const val LEGACY_FILE_NAME = "komga-reader-secrets.xml"
    private const val NEW_FILE_NAME = "inkleaf-secrets.xml"

    fun migrate(sharedPrefsDir: File): MigrationResult {
        val legacyFile = File(sharedPrefsDir, LEGACY_FILE_NAME)
        val newFile = File(sharedPrefsDir, NEW_FILE_NAME)

        // If there's no legacy file, migration is not needed
        if (!legacyFile.exists() || !sharedPrefsDir.exists()) {
            return MigrationResult.NotNeeded
        }

        // If the new file already exists, migration is complete
        if (newFile.exists()) {
            return MigrationResult.AlreadyPresent
        }

        return try {
            // Copy the legacy file to the new name
            legacyFile.copyTo(newFile, overwrite = false)
            // Verify the copy succeeded
            if (newFile.exists()) {
                // Delete the legacy file if copy succeeded
                legacyFile.delete()
                MigrationResult.Migrated
            } else {
                throw IllegalStateException("Copy operation succeeded but destination file does not exist")
            }
        } catch (e: Exception) {
            // On any failure, keep the legacy file and report failure
            MigrationResult.Failed(e.message ?: e.toString())
        }
    }
}
