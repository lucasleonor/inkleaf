package com.inkleaf.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.db.MIGRATION_17_18
import com.inkleaf.data.db.MIGRATION_18_19
import com.inkleaf.data.db.MIGRATION_19_20
import com.inkleaf.data.db.NovelBookmarkEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves the migrations up to the bookmark table are non-destructive: a v17 database with an
 * existing row in `read_progress` is opened through the real migration chain (17→18→19; the
 * `novel_bookmark` table lands in MIGRATION_18_19, after MIGRATION_17_18's `reading_session`).
 * Afterwards (a) the old row must be intact (no wipe) and (b) the new `novel_bookmark` table must
 * be usable. `exportSchema = false` → no MigrationTestHelper; instead the v17 DB is created raw and
 * then opened via Room with the migrations.
 *
 * Ran on: Instrumented (connectedAndroidTest) — real SQLite, no in-memory fake.
 */
@RunWith(AndroidJUnit4::class)
class NovelBookmarkMigrationTest {

    private val dbName = "migration-test-bookmark-${System.nanoTime()}.db"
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
    fun migration17to19_createsNovelBookmark_withoutDeletingExistingData() = runBlocking {
        // 1. create v17 DB raw: full v17 schema + one existing read_progress row.
        createV17DatabaseWithReadProgressRow()

        // 2. Open via Room with the real migrations (target version = 19; chain 17→18→19).
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_17_18, MIGRATION_18_19)
            .allowMainThreadQueries()
            .build()

        // 3a. Existing data survived the migration (no destructive wipe).
        val survivor = db.readProgressDao().get("survivor-book")
        assertEquals("survivor-book", survivor?.bookRemoteId)
        assertEquals(5, survivor?.page)

        // 3b. The new table is usable.
        db.novelBookmarkDao().insert(
            NovelBookmarkEntity(
                id = 0, sourceId = 1, bookId = "novel-1", xpointer = "/body/DocFragment[2].0",
                number = 1, label = "Intro", snippet = "the quick brown fox", createdAt = 99,
            ),
        )
        val loaded = db.novelBookmarkDao().observe(1, "novel-1").first().single()
        assertEquals("/body/DocFragment[2].0", loaded.xpointer)
        assertEquals("Intro", loaded.label)

        db.close()
    }

    @Test
    fun migration19to20_addsMarkerStyleAndColor_withoutDeletingExistingData() = runBlocking {
        // 1. create v19 DB raw: full v19 schema + one novel_bookmark + the old global
        //    marker setting (bookmark_marker_style = MARGIN).
        createV19DatabaseWithBookmarkRow()

        // 2. Open via Room with the real migration (target version = 20; chain only 19→20).
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()

        // 3. The new columns exist, the existing row survived and the previous (global)
        //    marker style was carried over (not the new FLAG default); the color is default black.
        val loaded = db.novelBookmarkDao().observe(2, "novel-9").first().single()
        assertEquals("/body/DocFragment[3].0", loaded.xpointer)
        assertEquals("Chapter", loaded.label)
        assertEquals("MARGIN", loaded.markerStyle)
        assertEquals(0xFF000000.toInt(), loaded.color)

        db.close()
    }

    @Test
    fun migration19to20_ohneGlobaleMarkerEinstellung_faelltAufUnderlineZurueck() = runBlocking {
        // 1. Create v19 DB raw WITH existing bookmarks, but WITHOUT the global
        //    bookmark_marker_style setting (common real case: user never changed the style).
        createV19DatabaseWithBookmarkRow(markerSetting = null)

        // 2. Open via Room with the real migration (19→20).
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()

        // 3. If the setting is missing, the COALESCE fallback kicks in with 'UNDERLINE' (not the new
        //    FLAG default), so the existing row keeps its previous (global default) look.
        val loaded = db.novelBookmarkDao().observe(2, "novel-9").first().single()
        assertEquals("UNDERLINE", loaded.markerStyle)
        assertEquals(0xFF000000.toInt(), loaded.color)

        db.close()
    }

    /**
     * Creates a complete v19 database (all v17 tables + `reading_session` from 17→18 +
     * `novel_bookmark` from 18→19, in the pre-v20 schema WITHOUT markerStyle/color), one existing row in
     * `novel_bookmark` and — when [markerSetting] is not null — the old global marker setting.
     * As with the v17 variant, the full schema must be present because Room validates ALL
     * tables when opening.
     */
    private fun createV19DatabaseWithBookmarkRow(markerSetting: String? = "MARGIN") {
        val callback = object : SupportSQLiteOpenHelper.Callback(19) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `server` (" +
                        "`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, " +
                        "`username` TEXT, `apiKeyCiphertext` TEXT, `apiKeyIv` TEXT, " +
                        "`passwordCiphertext` TEXT, `passwordIv` TEXT, " +
                        "`kind` TEXT NOT NULL DEFAULT 'KOMGA', " +
                        "`extrasCiphertext` TEXT, `extrasIv` TEXT, PRIMARY KEY(`id`))",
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
                        "`ditherMode` TEXT NOT NULL, `ditherLevels` INTEGER NOT NULL, `builtIn` INTEGER NOT NULL, " +
                        "`pluginPackage` TEXT)",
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
                        "`sourceId` INTEGER NOT NULL, `remoteId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`position` INTEGER NOT NULL)",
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
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `plugin_repos` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL, `name` TEXT)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_plugin_repos_url` ON `plugin_repos` (`url`)")
                // reading_session: from MIGRATION_17_18.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reading_session` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`readerKind` TEXT NOT NULL, `bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, " +
                        "`startTs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL)",
                )
                // novel_bookmark: from MIGRATION_18_19, WITHOUT markerStyle/color (added by 19→20).
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `novel_bookmark` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sourceId` INTEGER NOT NULL, `bookId` TEXT NOT NULL, " +
                        "`xpointer` TEXT NOT NULL, `number` INTEGER NOT NULL, " +
                        "`label` TEXT, `snippet` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_novel_bookmark_sourceId_bookId` " +
                        "ON `novel_bookmark` (`sourceId`, `bookId`)",
                )
                // Old global marker setting: existing bookmarks should keep it.
                // null = never set (tests the COALESCE 'UNDERLINE' fallback of the migration).
                if (markerSetting != null) {
                    db.execSQL(
                        "INSERT INTO `settings` (`key`,`value`) VALUES ('bookmark_marker_style', '$markerSetting')",
                    )
                }
                db.execSQL(
                    "INSERT INTO `novel_bookmark` " +
                        "(`sourceId`,`bookId`,`xpointer`,`number`,`label`,`snippet`,`createdAt`) " +
                        "VALUES (2, 'novel-9', '/body/DocFragment[3].0', 1, 'Chapter', 'lorem ipsum', 1000)",
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        helper.writableDatabase.close()
        helper.close()
    }

    /**
     * Creates a complete v17 database (all tables in the v17 schema, exactly as Room
     * would have them after migrations 1→17) and one existing row in `read_progress`. The full
     * schema is needed because Room validates ALL tables when opening — a partial DB would fail on
     * a missing table (harness error, not migration).
     */
    private fun createV17DatabaseWithReadProgressRow() {
        val callback = object : SupportSQLiteOpenHelper.Callback(17) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `server` (" +
                        "`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, " +
                        "`username` TEXT, `apiKeyCiphertext` TEXT, `apiKeyIv` TEXT, " +
                        "`passwordCiphertext` TEXT, `passwordIv` TEXT, " +
                        "`kind` TEXT NOT NULL DEFAULT 'KOMGA', " +
                        "`extrasCiphertext` TEXT, `extrasIv` TEXT, PRIMARY KEY(`id`))",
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
                        "`ditherMode` TEXT NOT NULL, `ditherLevels` INTEGER NOT NULL, `builtIn` INTEGER NOT NULL, " +
                        "`pluginPackage` TEXT)",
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
                        "`sourceId` INTEGER NOT NULL, `remoteId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`position` INTEGER NOT NULL)",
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
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `plugin_repos` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL, `name` TEXT)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_plugin_repos_url` ON `plugin_repos` (`url`)")
                db.execSQL(
                    "INSERT INTO `read_progress` " +
                        "(`bookRemoteId`,`sourceId`,`page`,`completed`,`totalPages`,`dirty`,`updatedAt`) " +
                        "VALUES ('survivor-book', 1, 5, 0, 20, 1, 1000)",
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        // Write access triggers onCreate and commits the v17 tables.
        helper.writableDatabase.close()
        helper.close()
    }
}
