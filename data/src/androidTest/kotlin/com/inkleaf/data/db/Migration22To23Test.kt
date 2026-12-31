package com.inkleaf.data.db

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-disk verification that [MIGRATION_22_23] creates the `library_series` table and leaves
 * existing data intact. [exportSchema] is false, so [androidx.room.testing.MigrationTestHelper]
 * cannot be used. Instead we hand-build a v22 on-disk database and drive the migration via
 * Room's [Room.databaseBuilder] + [addMigrations]. In-memory upgrade tests are falsely green for
 * on-disk regressions, so this uses a real on-disk SQLite file.
 */
@RunWith(AndroidJUnit4::class)
class Migration22To23Test {
    private val dbName = "migration-22-23-test-${System.nanoTime()}.db"
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun deleteOldDb() { ctx.deleteDatabase(dbName) }
    @After fun cleanup() { ctx.deleteDatabase(dbName) }

    @Test
    fun migrate22To23_createsLibrarySeries_preservesExistingData() {
        createV22Database()

        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()

        val rawDb = db.openHelper.writableDatabase

        // Existing read_progress row must survive the migration.
        rawDb.query("SELECT COUNT(*) FROM `read_progress`").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }

        // The new library_series table must be usable with its composite PK.
        rawDb.execSQL(
            "INSERT INTO `library_series` (`sourceId`, `seriesRemoteId`, `title`, `addedAt`) " +
                "VALUES (1, 's1', 'Series One', 1000)"
        )
        rawDb.query("SELECT `title` FROM `library_series` WHERE `sourceId` = 1 AND `seriesRemoteId` = 's1'")
            .use { c ->
                c.moveToFirst()
                assertEquals("Series One", c.getString(0))
            }

        db.close()
    }

    /** Builds a minimal v22 on-disk database with the core tables of that version. */
    private fun createV22Database() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(22) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `server` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `kind` TEXT NOT NULL DEFAULT 'KOMGA', `username` TEXT, `apiKeyCiphertext` TEXT, `apiKeyIv` TEXT, `passwordCiphertext` TEXT, `passwordIv` TEXT, `extrasCiphertext` TEXT, `extrasIv` TEXT, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `downloads` (`bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, `seriesRemoteId` TEXT NOT NULL, `title` TEXT NOT NULL, `format` TEXT NOT NULL, `localPath` TEXT NOT NULL, `totalPages` INTEGER NOT NULL, `seriesTitle` TEXT NOT NULL DEFAULT '', `seriesCoverUrl` TEXT, PRIMARY KEY(`bookRemoteId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `shelves` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `sources` TEXT NOT NULL, `defaultContentType` TEXT)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `series_overrides` (`sourceId` INTEGER NOT NULL, `seriesRemoteId` TEXT NOT NULL, `contentType` TEXT NOT NULL, PRIMARY KEY(`sourceId`, `seriesRemoteId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `read_progress` (`bookRemoteId` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, `page` INTEGER NOT NULL, `completed` INTEGER NOT NULL, `totalPages` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`bookRemoteId`))")

                    // Seed one read_progress row to verify data survives the migration.
                    db.execSQL(
                        "INSERT INTO `read_progress` " +
                            "(`bookRemoteId`, `sourceId`, `page`, `completed`, `totalPages`, `dirty`, `updatedAt`) " +
                            "VALUES ('b1', 1, 3, 1, 10, 0, 123)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()
    }
}
