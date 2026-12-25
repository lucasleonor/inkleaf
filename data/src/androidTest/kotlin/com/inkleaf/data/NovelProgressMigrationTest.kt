package com.inkleaf.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.db.MIGRATION_11_12
import com.inkleaf.data.db.NovelProgressEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves that MIGRATION_11_12 is non-destructive: a v11 database with an
 * existing row in `read_progress` is opened via the real migration. Afterwards
 * (a) the old row must be UNCHANGED (no wipe) and (b) the new
 * `novel_progress` table must be usable. `exportSchema = false` → no MigrationTestHelper;
 * instead the v11 DB is created raw and then opened via Room with the migration.
 *
 * Runs on: Instrumented (connectedAndroidTest) — real SQLite, no in-memory fake.
 */
@RunWith(AndroidJUnit4::class)
class NovelProgressMigrationTest {

    private val dbName = "migration-test-${System.nanoTime()}.db"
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
    fun migration11to12_createsNovelProgressWithoutDeletingExistingData() = runBlocking {
        // 1. Create v11 DB raw: only the read_progress table relevant here + one row.
        createV11DatabaseWithReadProgressRow()

        // 2. Open via Room with the real migration (target version = 12).
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_11_12)
            .allowMainThreadQueries()
            .build()

        // 3a. Existing data survived the migration (no destructive wipe).
        val survivor = db.readProgressDao().get("survivor-book")
        assertEquals("survivor-book", survivor?.bookRemoteId)
        assertEquals(5, survivor?.page)

        // 3b. The new table is usable.
        db.novelProgressDao().upsert(
            NovelProgressEntity(1, "novel-1", "/body/DocFragment[2].0", 0.5f, true, 99),
        )
        val loaded = db.novelProgressDao().get(1, "novel-1")!!
        assertEquals("/body/DocFragment[2].0", loaded.anchor)
        assertEquals(0.5f, loaded.fraction, 0.0001f)

        db.close()
    }

    /**
     * Creates a complete v11 database (all tables in the v11 schema, exactly as Room
     * would have them after migrations 1→11) and one existing row in `read_progress`. The full
     * schema is needed because Room validates ALL tables when opening — a partial DB would fail on
     * a missing table (harness error, not migration).
     */
    private fun createV11DatabaseWithReadProgressRow() {
        val callback = object : SupportSQLiteOpenHelper.Callback(11) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `server` (" +
                        "`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, " +
                        "`username` TEXT, `apiKeyCiphertext` TEXT, `apiKeyIv` TEXT, " +
                        "`passwordCiphertext` TEXT, `passwordIv` TEXT, PRIMARY KEY(`id`))",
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
        // Write access triggers onCreate and commits the v11 table.
        helper.writableDatabase.close()
        helper.close()
    }
}
