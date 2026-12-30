package com.inkleaf.data.db

import com.inkleaf.data.legacy.migration.LegacyFileMigration
import com.inkleaf.data.legacy.migration.LegacyFileMigration.FilePair
import java.io.File
import java.time.Instant

/**
 * One-time carry-over of the Room database file `komga-reader.db` (plus existing `-wal`/`-shm`/`-journal`
 * sidecars) to `inkleaf.db*`, guarded by the `inkleaf.db.migrated` marker. Pure `java.io.File` based,
 * so it runs on the JVM in a temp dir when unit-testing.
 */
object LegacyDbFileMigration {

    const val LEGACY_DB_NAME = "komga-reader.db"
    const val NEW_DB_NAME = "inkleaf.db"
    val SIDECAR_SUFFIXES = listOf("-wal", "-shm", "-journal")

    /**
     * Migrates legacy komga-reader.db to inkleaf.db if the marker file does not exist.
     * Delegates to [LegacyFileMigration]: copies the legacy db and all sidecars
     * to the new names, writes the marker, then deletes the legacy files.
     */
    fun migrate(databasesDir: File): LegacyFileMigration.MigrationResult {
        val main = FilePair(
            File(databasesDir, LEGACY_DB_NAME),
            File(databasesDir, NEW_DB_NAME)
        )
        val supporting = SIDECAR_SUFFIXES.map {
            FilePair(
                File(databasesDir, LEGACY_DB_NAME + it),
                File(databasesDir, NEW_DB_NAME + it)
            )
        }
        return LegacyFileMigration.migrate(main, supporting)
    }
}
