package com.inkleaf.data.security

import com.inkleaf.data.legacy.migration.LegacyFileMigration
import com.inkleaf.data.legacy.migration.LegacyFileMigration.FilePair
import java.io.File

object LegacySecretsPrefsMigration {
    private const val LEGACY_FILE_NAME = "komga-reader-secrets.xml"
    private const val NEW_FILE_NAME = "inkleaf-secrets.xml"

    fun migrate(sharedPrefsDir: File): LegacyFileMigration.MigrationResult =
        LegacyFileMigration.migrate(
            FilePair(
                File(sharedPrefsDir, LEGACY_FILE_NAME),
                File(sharedPrefsDir, NEW_FILE_NAME)
            )
        )
}
