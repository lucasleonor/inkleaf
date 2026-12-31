package com.inkleaf.data.db

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-disk verification that [MIGRATION_23_24] adds the nullable `seriesRemoteId` column to
 * `read_progress`, backfills it from `downloads` where the book was downloaded, and leaves
 * rows of non-downloaded books null. Same hand-built on-disk approach as [Migration22To23Test]
 * ([exportSchema] is false, so MigrationTestHelper cannot be used).
 */
@RunWith(AndroidJUnit4::class)
class Migration23To24Test {
    private val dbName = "migration-23-24-test-${System.nanoTime()}.db"
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun deleteOldDb() { ctx.deleteDatabase(dbName) }
    @After fun cleanup() { ctx.deleteDatabase(dbName) }

    @Test
    fun migrate23To24_addsSeriesRemoteId_backfillsFromDownloads() {
        createV23Database()

        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_23_24)
            .allowMainThreadQueries()
            .build()

        val rawDb = db.openHelper.writableDatabase

        // Downloaded book: seriesRemoteId backfilled from the downloads row.
        rawDb.query(
            "SELECT `seriesRemoteId`, `page` FROM `read_progress` WHERE `bookRemoteId` = 'b1'"
        ).use { c ->
            c.moveToFirst()
            assertEquals("s1", c.getString(0))
            assertEquals(3, c.getInt(1)) // original data intact
        }

        // Non-downloaded book: column exists but stays null (legacy row).
        rawDb.query(
            "SELECT `seriesRemoteId` FROM `read_progress` WHERE `bookRemoteId` = 'b2'"
        ).use { c ->
            c.moveToFirst()
            assertNull(c.getString(0))
        }

        // The (sourceId, seriesRemoteId) index used by the per-series last-read lookup must exist.
        rawDb.query(
            "SELECT COUNT(*) FROM `sqlite_master` WHERE `type` = 'index' " +
                "AND `name` = 'index_read_progress_sourceId_seriesRemoteId'"
        ).use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }

        db.close()
    }

    /** Builds a minimal v23 on-disk database with the core tables of that version. */
    private fun createV23Database() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(23) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `server` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `kind` TEXT NOT NULL DEFAULT 'KOMGA', `username` TEXT, `apiKeyCiphertext` TEXT, `apiKeyIv` TEXT, `passwordCiphertext` TEXT, `passwordIv` TEXT, `extrasCiphertext` TEXT, `extrasIv` TEXT, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `downloads` (`bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, `seriesRemoteId` TEXT NOT NULL, `title` TEXT NOT NULL, `format` TEXT NOT NULL, `localPath` TEXT NOT NULL, `totalPages` INTEGER NOT NULL, `seriesTitle` TEXT NOT NULL DEFAULT '', `seriesCoverUrl` TEXT, PRIMARY KEY(`bookRemoteId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `shelves` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `sources` TEXT NOT NULL, `defaultContentType` TEXT)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `series_overrides` (`sourceId` INTEGER NOT NULL, `seriesRemoteId` TEXT NOT NULL, `contentType` TEXT NOT NULL, PRIMARY KEY(`sourceId`, `seriesRemoteId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `read_progress` (`bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, `page` INTEGER NOT NULL, `completed` INTEGER NOT NULL, `totalPages` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`bookRemoteId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `library_series` (`sourceId` INTEGER NOT NULL, `seriesRemoteId` TEXT NOT NULL, `title` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`sourceId`, `seriesRemoteId`))")

                    // One downloaded book (b1 -> series s1) and one streamed-only book (b2).
                    db.execSQL(
                        "INSERT INTO `downloads` " +
                            "(`bookRemoteId`, `sourceId`, `seriesRemoteId`, `title`, `format`, `localPath`, `totalPages`) " +
                            "VALUES ('b1', 1, 's1', 'Vol 1', 'CBZ', 'content://x', 10)"
                    )
                    db.execSQL(
                        "INSERT INTO `read_progress` " +
                            "(`bookRemoteId`, `sourceId`, `page`, `completed`, `totalPages`, `dirty`, `updatedAt`) " +
                            "VALUES ('b1', 1, 3, 1, 10, 0, 123)"
                    )
                    db.execSQL(
                        "INSERT INTO `read_progress` " +
                            "(`bookRemoteId`, `sourceId`, `page`, `completed`, `totalPages`, `dirty`, `updatedAt`) " +
                            "VALUES ('b2', 1, 1, 0, 10, 1, 456)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()
    }
}
