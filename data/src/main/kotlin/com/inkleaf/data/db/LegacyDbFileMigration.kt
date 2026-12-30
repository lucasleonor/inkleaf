package com.inkleaf.data.db

import java.io.File
import java.time.Instant

/**
 * One-time carry-over of the Room database file `komga-reader.db` (plus existing `-wal`/`-shm`/`-journal`
 * sidecars) to `inkleaf.db*`, guarded by the `inkleaf.db.migrated` marker. Pure `java.io.File` based,
 * so it runs on the JVM in a temp dir when unit-testing.
 */
object LegacyDbFileMigration {

    sealed interface MigrationResult {
        data object NotNeeded : MigrationResult
        data object AlreadyMigrated : MigrationResult
        data object Migrated : MigrationResult
        data class Failed(val reason: String) : MigrationResult
    }

    const val LEGACY_DB_NAME = "komga-reader.db"
    const val NEW_DB_NAME = "inkleaf.db"
    const val MARKER_NAME = NEW_DB_NAME + ".migrated"
    val SIDECAR_SUFFIXES = listOf("-wal", "-shm", "-journal")

    /**
     * Migrates legacy komga-reader.db to inkeaf.db if the marker file does not exist.
     * The migration copies the legacy db and all sidecars to the new names,
     * then deletes the legacy files.
     *
     * Returns:
     * - MigrationResult.NotNeeded if no legacy db exists
     * - MigrationResult.AlreadyMigrated if marker file exists and both dbs exist (corner case)
     * - MigrationResult.Migrated if migration succeeds
     * - MigrationResult.Failed(reason) if migration fails
     */
    fun migrate(databasesDir: File): MigrationResult {
        // Treat missing databases directory as NotNeeded
        if (!databasesDir.exists() || !databasesDir.isDirectory) {
            return MigrationResult.NotNeeded
        }

        val legacyDb = File(databasesDir, LEGACY_DB_NAME)
        val newDb = File(databasesDir, NEW_DB_NAME)
        val marker = File(databasesDir, MARKER_NAME)

        // No legacy db -> nothing to migrate, touch nothing (covers fresh installs and the
        // steady state where only the new db exists)
        if (!legacyDb.exists()) {
            return MigrationResult.NotNeeded
        }

        // If the marker exists, we've already migrated (steady state)
        if (marker.exists()) {
            if (newDb.exists()) {
                // Both marker and new db exist -> AlreadyMigrated
                // Ensure legacy files (if somehow still there) are cleaned up
                legacyDb.delete()
                SIDECAR_SUFFIXES.map { suffix -> File(databasesDir, LEGACY_DB_NAME + suffix) }.forEach { it.delete() }
                return MigrationResult.AlreadyMigrated
            } else {
                // Marker exists but new db doesn't - treat as NotNeeded (corner case cleanup)
                return MigrationResult.NotNeeded
            }
        }

        // Legacy and new db both exist without marker: a previous migration attempt failed.
        // Keep the legacy files (they are the only real data) and report failure.
        if (newDb.exists()) {
            return MigrationResult.Failed("new db exists without migration marker; legacy db kept")
        }

        // Perform the migration
        return try {
            // Copy main db
            if (!legacyDb.copyTo(newDb, overwrite = true)) {
                return MigrationResult.Failed("Failed to copy main database file")
            }

            // Copy sidecars
            var allSidecarsCopied = true
            SIDECAR_SUFFIXES.forEach { suffix ->
                val legacySidecar = File(databasesDir, LEGACY_DB_NAME + suffix)
                if (legacySidecar.exists()) {
                    val newSidecar = File(databasesDir, NEW_DB_NAME + suffix)
                    if (!legacySidecar.copyTo(newSidecar, overwrite = true)) {
                        allSidecarsCopied = false
                    }
                }
            }

            if (!allSidecarsCopied) {
                // Rollback: delete the new db and sidecars
                newDb.delete()
                File(databasesDir, NEW_DB_NAME + "-wal").delete()
                File(databasesDir, NEW_DB_NAME + "-shm").delete()
                File(databasesDir, NEW_DB_NAME + "-journal").delete()
                return MigrationResult.Failed("Failed to copy one or more sidecar files")
            }

            // Write marker
            if (!marker.createNewFile()) {
                // Marker creation failed - rollback
                newDb.delete()
                File(databasesDir, NEW_DB_NAME + "-wal").delete()
                File(databasesDir, NEW_DB_NAME + "-shm").delete()
                File(databasesDir, NEW_DB_NAME + "-journal").delete()
                return MigrationResult.Failed("Failed to create migration marker file")
            }

            // Delete legacy files
            legacyDb.delete()
            SIDECAR_SUFFIXES.map { suffix -> File(databasesDir, LEGACY_DB_NAME + suffix) }
                .forEach { it.delete() }

            MigrationResult.Migrated
        } catch (e: Exception) {
            MigrationResult.Failed("Migration failed: ${e.message ?: e.toString()}")
        }
    }

    /**
     * Copies the file and returns true if successful, false otherwise.
     */
    private fun File.copyTo(target: File, overwrite: Boolean): Boolean {
        if (!exists()) return false
        if (target.exists() && !overwrite) return false
        
        try {
            inputStream().use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            return true
        } catch (e: Exception) {
            return false
        }
    }
}
