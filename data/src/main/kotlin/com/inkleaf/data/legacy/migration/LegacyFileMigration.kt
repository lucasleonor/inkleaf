package com.inkleaf.data.legacy.migration

import java.io.File

/**
 * Pure `java.io.File` based (no android.util.Log) so it runs on the JVM in a temp dir
 * when unit-testing; callers log the [MigrationResult] themselves.
 */
object LegacyFileMigration {
    data class FilePair(val legacy: File, val new: File)

    sealed class MigrationResult {
        object NotNeeded : MigrationResult()
        object Migrated : MigrationResult()
        data class Failed(val reason: String) : MigrationResult()
    }

    const val MARKER_SUFFIX = ".migrated"

    fun migrate(main: FilePair, supporting: List<FilePair> = emptyList()): MigrationResult {
        val marker = File(main.new.path + MARKER_SUFFIX)
        if (marker.exists()) {
            // Already migrated. If the new file is there too, leftover legacy files are
            // stale — remove them best-effort. If the new file is missing (corner case),
            // keep the legacy files: they are the only real data.
            if (main.new.exists()) deleteLegacy(main, supporting)
            return MigrationResult.NotNeeded
        }
        if (!main.legacy.exists()) {
            return MigrationResult.NotNeeded
        }

        // If the new file exists without a marker, a previous run was likely interrupted:
        // the legacy file is still the source of truth, so we overwrite the new one.

        // Perform the migration
        return try {
            // Copy main db
            if (!main.copy(overwrite = true)) {
                return MigrationResult.Failed("Failed to copy main database file")
            }

            // Copy sidecars
            var allSidecarsCopied = true
            supporting.forEach {
                if (it.legacy.exists()) {
                    if (!it.copy(overwrite = true)) {
                        allSidecarsCopied = false
                    }
                }
            }

            if (!allSidecarsCopied) {
                rollback(main, supporting)
                return MigrationResult.Failed("Failed to copy one or more sidecar files")
            }

            // Write marker
            if (!marker.createNewFile()) {
                rollback(main, supporting)
                return MigrationResult.Failed("Failed to create migration marker file")
            }
            // Migration complete and guarded by the marker: delete the legacy files
            // best-effort — a failed delete must not fail the migration.
            deleteLegacy(main, supporting)
            MigrationResult.Migrated
        } catch (e: Exception) {
            rollback(main, supporting)
            MigrationResult.Failed("Migration failed: ${e.message ?: e.toString()}")
        }
    }

    private fun rollback(main: FilePair, supporting: List<FilePair>) {
        main.new.delete()
        supporting.forEach { it.new.delete() }
    }

    private fun deleteLegacy(main: FilePair, supporting: List<FilePair>) {
        main.legacy.delete()
        supporting.forEach { it.legacy.delete() }
    }

    /**
     * Copies the file and returns true if successful, false otherwise.
     */
    private fun FilePair.copy(overwrite: Boolean): Boolean {
        if (!legacy.exists()) return false
        if (new.exists() && !overwrite) return false

        return runCatching {
            legacy.inputStream().use { input ->
                new.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }.isSuccess
    }
}