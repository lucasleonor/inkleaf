package com.inkleaf.data.db

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves that MIGRATION_14_15 is non-destructive: a v14 database with an
 * existing row in `server` is opened via the real migration. Afterwards
 * (a) the old server row must be UNCHANGED (no wipe) and (b) the new
 * columns `extrasCiphertext` and `extrasIv` must exist with NULL for legacy data.
 *
 * Runs as an instrumented test (connectedAndroidTest) — real SQLite, no in-memory fake.
 * `exportSchema = false` → no MigrationTestHelper; instead the v14 DB is created raw
 * and then opened via Room with the migration (like CollectionsMigrationTest).
 */
@RunWith(AndroidJUnit4::class)
class Migration14To15Test {

    private val dbName = "migration-14-15-test-${System.nanoTime()}.db"
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun deleteOldDb() {
        ctx.deleteDatabase(dbName)
    }

    @After
    fun cleanup() {
        ctx.deleteDatabase(dbName)
    }

    @Test
    fun migrate14To15_behaeltServerZeile_undFuegtExtrasSpaltenHinzu() {
        // 1. Create v14 DB raw: complete v14 schema + one existing row in `server`.
        createV14DatabaseWithServerRow()

        // 2. Open via Room with the real migration (target version = 15).
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_14_15)
            .allowMainThreadQueries()
            .build()

        // 3a. Existing data survived the migration (no destructive wipe).
        val cursor = db.openHelper.readableDatabase.query(
            "SELECT `name`, `baseUrl`, `extrasCiphertext`, `extrasIv` FROM `server` WHERE `id` = 1",
        )
        assertTrue("server row must still exist after the migration", cursor.moveToFirst())
        assertEquals("TestServer", cursor.getString(0))
        assertEquals("https://komga.example.com", cursor.getString(1))

        // 3b. New columns are NULL for legacy data (no default).
        assertTrue("extrasCiphertext must be NULL for legacy data", cursor.isNull(2))
        assertTrue("extrasIv must be NULL for legacy data", cursor.isNull(3))
        cursor.close()

        db.close()
    }

    /**
     * Creates a complete v14 database (all tables in the v14 schema, exactly as Room
     * would have them after migrations 1→14) and one existing row in `server`. The full schema
     * is needed because Room validates ALL tables when opening — a partial DB would fail on a
     * missing table.
     *
     * NOT NULL columns of the `server` table in v14:
     * - `id` INTEGER NOT NULL
     * - `name` TEXT NOT NULL
     * - `baseUrl` TEXT NOT NULL
     * - `kind` TEXT NOT NULL DEFAULT 'KOMGA'
     * All other columns (`username`, `apiKeyCiphertext`, `apiKeyIv`, `passwordCiphertext`,
     * `passwordIv`) are nullable.
     */
    private fun createV14DatabaseWithServerRow() {
        val callback = object : SupportSQLiteOpenHelper.Callback(14) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `server` (" +
                        "`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, " +
                        "`username` TEXT, `apiKeyCiphertext` TEXT, `apiKeyIv` TEXT, " +
                        "`passwordCiphertext` TEXT, `passwordIv` TEXT, " +
                        "`kind` TEXT NOT NULL DEFAULT 'KOMGA', PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `downloads` (" +
                        "`bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, " +
                        "`seriesRemoteId` TEXT NOT NULL, `title` TEXT NOT NULL, `format` TEXT NOT NULL, " +
                        "`localPath` TEXT NOT NULL, `totalPages` INTEGER NOT NULL, " +
                        "`seriesTitle` TEXT NOT NULL DEFAULT '', `seriesCoverUrl` TEXT, " +
                        "PRIMARY KEY(`bookRemoteId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `shelves` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`sources` TEXT NOT NULL, `defaultContentType` TEXT)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `series_overrides` (" +
                        "`sourceId` INTEGER NOT NULL, `seriesRemoteId` TEXT NOT NULL, " +
                        "`contentType` TEXT NOT NULL, PRIMARY KEY(`sourceId`, `seriesRemoteId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `read_progress` (" +
                        "`bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, `page` INTEGER NOT NULL, " +
                        "`completed` INTEGER NOT NULL, `totalPages` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`bookRemoteId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `color_profiles` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`saturation` REAL NOT NULL, `contrast` REAL NOT NULL, `brightness` REAL NOT NULL, " +
                        "`blackPoint` REAL NOT NULL, `whitePoint` REAL NOT NULL, `gamma` REAL NOT NULL, " +
                        "`sharpenAmount` REAL NOT NULL, `sharpenRadius` INTEGER NOT NULL, " +
                        "`ditherMode` TEXT NOT NULL, `ditherLevels` INTEGER NOT NULL, `builtIn` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `novel_progress` (" +
                        "`sourceId` INTEGER NOT NULL, `bookId` TEXT NOT NULL, `anchor` TEXT NOT NULL, " +
                        "`fraction` REAL NOT NULL, `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`sourceId`, `bookId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `collections` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `collection_members` (" +
                        "`rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `collectionId` INTEGER NOT NULL, " +
                        "`sourceId` INTEGER NOT NULL, `remoteId` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `position` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_collection_members_collectionId` ON `collection_members` (`collectionId`)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `collection_sync_links` (" +
                        "`collectionId` INTEGER NOT NULL, `sourceId` INTEGER NOT NULL, " +
                        "`remoteCollectionId` TEXT, `status` TEXT NOT NULL, `dirty` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`collectionId`, `sourceId`))",
                )
                // Existing row: simulates a server configured before the migration.
                db.execSQL(
                    "INSERT INTO `server` (`id`,`name`,`baseUrl`,`kind`) VALUES (1,'TestServer','https://komga.example.com','KOMGA')",
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        // Write access triggers onCreate and commits the v14 schema.
        helper.writableDatabase.close()
        helper.close()
    }
}
