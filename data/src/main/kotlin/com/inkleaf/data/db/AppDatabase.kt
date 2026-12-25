package com.inkleaf.data.db

import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SettingEntity::class, ServerEntity::class, DownloadEntity::class, ShelfEntity::class,
        SeriesOverrideEntity::class, ReadProgressEntity::class, ColorProfileEntity::class,
        NovelProgressEntity::class, NovelBookmarkEntity::class,
        CollectionEntity::class, CollectionMemberEntity::class, CollectionSyncLinkEntity::class,
        PluginRepoEntity::class, ReadingSessionEntity::class, SeriesAutoTypeEntity::class,
    ],
    version = 22,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun settingsDao(): SettingsDao
    abstract fun serverDao(): ServerDao
    abstract fun downloadDao(): DownloadDao
    abstract fun shelfDao(): ShelfDao
    abstract fun seriesOverrideDao(): SeriesOverrideDao
    abstract fun readProgressDao(): ReadProgressDao
    abstract fun colorProfileDao(): ColorProfileDao
    abstract fun novelProgressDao(): NovelProgressDao
    abstract fun novelBookmarkDao(): NovelBookmarkDao
    abstract fun collectionDao(): CollectionDao
    abstract fun pluginRepoDao(): PluginRepoDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun seriesAutoTypeDao(): SeriesAutoTypeDao
}

/** v1 → v2: downloads table added. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `downloads` (
                `bookRemoteId` TEXT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `seriesRemoteId` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `format` TEXT NOT NULL,
                `localPath` TEXT NOT NULL,
                `totalPages` INTEGER NOT NULL,
                PRIMARY KEY(`bookRemoteId`)
            )""",
        )
    }
}

/** v2 → v3: username column added to the server table. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `server` ADD COLUMN `username` TEXT")
    }
}

/** v3 → v4: shelves table added for user-defined groups. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `shelves` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `contentType` TEXT NOT NULL,
                `sourceIds` TEXT NOT NULL
            )""",
        )
    }
}

/**
 * v4 → v5: Keystore-encrypted credential columns in the server table.
 * Replaces EncryptedSharedPreferences with AndroidKeyStore + AES/GCM blobs.
 * Existing rows get NULL in all new columns — the user must re-enter the
 * credentials once after the update (migration from EncryptedSharedPreferences
 * is not possible because the key is device-specific and the ciphering changes).
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `server` ADD COLUMN `apiKeyCiphertext` TEXT")
        db.execSQL("ALTER TABLE `server` ADD COLUMN `apiKeyIv` TEXT")
        db.execSQL("ALTER TABLE `server` ADD COLUMN `passwordCiphertext` TEXT")
        db.execSQL("ALTER TABLE `server` ADD COLUMN `passwordIv` TEXT")
    }
}

/**
 * v5 → v6: shelves table restructured. `contentType`+`sourceIds` (CSV)
 * become `sources` (encoded `id=container,…|…`) and nullable `defaultContentType`.
 * Existing groups are preserved: old sourceIds are carried over as "whole source",
 * the old contentType becomes the viewer default.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `shelves_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `sources` TEXT NOT NULL,
                `defaultContentType` TEXT
            )""",
        )
        db.execSQL(
            """INSERT INTO `shelves_new` (`id`, `name`, `sources`, `defaultContentType`)
               SELECT `id`, `name`, REPLACE(`sourceIds`, ',', '=|') || '=', `contentType`
               FROM `shelves`""",
        )
        db.execSQL("DROP TABLE `shelves`")
        db.execSQL("ALTER TABLE `shelves_new` RENAME TO `shelves`")
    }
}

/** v6 → v7: table for manual work content types (per source + series remote id). */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `series_overrides` (
                `sourceId` INTEGER NOT NULL,
                `seriesRemoteId` TEXT NOT NULL,
                `contentType` TEXT NOT NULL,
                PRIMARY KEY(`sourceId`, `seriesRemoteId`)
            )""",
        )
    }
}

/** v7 → v8: local read progress (offline-first, dirty → Sync). */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `read_progress` (
                `bookRemoteId` TEXT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `page` INTEGER NOT NULL,
                `completed` INTEGER NOT NULL,
                `totalPages` INTEGER NOT NULL,
                `dirty` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`bookRemoteId`)
            )""",
        )
    }
}

/** v8 → v9: series metadata (title/cover) on the download for offline browsing. */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `downloads` ADD COLUMN `seriesTitle` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `downloads` ADD COLUMN `seriesCoverUrl` TEXT")
    }
}

/**
 * Seeds the three bundled color filter profiles (Off, Boox Go Color 7 Gen2,
 * Boox Go Color 7 — Full) + the active pointer in the **v11 schema** (13 columns). Used by the
 * fresh-install callback (onCreate) and the self-healing (onOpen, when the table is empty).
 * NOT by MIGRATION_9_10 — that creates a 6-column table and seeds itself.
 */
private fun seedColorProfiles(db: SupportSQLiteDatabase) {
    val cols = "(`id`,`name`,`saturation`,`contrast`,`brightness`,`blackPoint`,`whitePoint`,`gamma`,`sharpenAmount`,`sharpenRadius`,`ditherMode`,`ditherLevels`,`builtIn`)"
    db.execSQL("INSERT OR REPLACE INTO `color_profiles` $cols VALUES (1,'Off',1.0,1.0,0.0,0.0,1.0,1.0,0.0,1,'NONE',16,1)")
    db.execSQL("INSERT OR REPLACE INTO `color_profiles` $cols VALUES (2,'Boox Go Color 7 Gen2',1.4,1.15,0.05,0.0,1.0,1.0,0.0,1,'NONE',16,1)")
    db.execSQL("INSERT OR REPLACE INTO `color_profiles` $cols VALUES (3,'Boox Go Color 7 — Full',1.4,1.15,0.05,0.05,0.95,1.2,0.6,1,'NONE',16,1)")
    db.execSQL("INSERT OR REPLACE INTO `settings` (`key`,`value`) VALUES ('active_color_profile_id','2')")
}

/**
 * v9 → v10: color_profiles table (phase 1, 6 columns) for E-Ink color filter profiles. Seeds two
 * built-ins (Off = neutral, Boox Go Color 7 Gen2 = Kaleido-tuned) and activates the Go-7 profile.
 */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Robust against an incompatible old table from parallel branch testing (e.g. a
        // `color_profiles` with additional NOT NULL columns): drop it before creating. In the
        // master lineage the table does not exist before v10 → a no-op for clean DBs.
        db.execSQL("DROP TABLE IF EXISTS `color_profiles`")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `color_profiles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `saturation` REAL NOT NULL,
                `contrast` REAL NOT NULL,
                `brightness` REAL NOT NULL,
                `builtIn` INTEGER NOT NULL
            )""",
        )
        // 6-column seed (phase-1 form). The phase-2 columns + the full built-in only come in
        // MIGRATION_10_11 — do NOT use the v11 seedColorProfiles (13 columns) here.
        db.execSQL("INSERT OR REPLACE INTO `color_profiles` (`id`,`name`,`saturation`,`contrast`,`brightness`,`builtIn`) VALUES (1,'Off',1.0,1.0,0.0,1)")
        db.execSQL("INSERT OR REPLACE INTO `color_profiles` (`id`,`name`,`saturation`,`contrast`,`brightness`,`builtIn`) VALUES (2,'Boox Go Color 7 Gen2',1.4,1.15,0.05,1)")
        db.execSQL("INSERT OR REPLACE INTO `settings` (`key`,`value`) VALUES ('active_color_profile_id','2')")
    }
}

/**
 * v10 → v11: phase-2 pixel pipeline columns (levels/gamma/unsharp/dither). The table is
 * **recreated** (instead of ALTER ADD COLUMN), because ALTER in SQLite requires a column
 * `DEFAULT` for `NOT NULL` — but the entity has no `@ColumnInfo(defaultValue=…)`, so
 * Room's schema validation after the migration would fail and `fallbackToDestructiveMigration`
 * would delete the WHOLE database (data loss). The new table has exactly the schema generated
 * by the entity (no column defaults); existing profiles are carried over with neutral phase-2
 * values. Additionally the demo built-in "Boox Go Color 7 — Full". The active pointer
 * stays unchanged.
 */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE `color_profiles_new` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`saturation` REAL NOT NULL, `contrast` REAL NOT NULL, `brightness` REAL NOT NULL, " +
                "`blackPoint` REAL NOT NULL, `whitePoint` REAL NOT NULL, `gamma` REAL NOT NULL, " +
                "`sharpenAmount` REAL NOT NULL, `sharpenRadius` INTEGER NOT NULL, " +
                "`ditherMode` TEXT NOT NULL, `ditherLevels` INTEGER NOT NULL, `builtIn` INTEGER NOT NULL)",
        )
        db.execSQL(
            "INSERT INTO `color_profiles_new` " +
                "(`id`,`name`,`saturation`,`contrast`,`brightness`,`blackPoint`,`whitePoint`,`gamma`,`sharpenAmount`,`sharpenRadius`,`ditherMode`,`ditherLevels`,`builtIn`) " +
                "SELECT `id`,`name`,`saturation`,`contrast`,`brightness`,0,1,1,0,1,'NONE',16,`builtIn` FROM `color_profiles`",
        )
        db.execSQL("DROP TABLE `color_profiles`")
        db.execSQL("ALTER TABLE `color_profiles_new` RENAME TO `color_profiles`")
        db.execSQL(
            "INSERT OR REPLACE INTO `color_profiles` " +
                "(`id`,`name`,`saturation`,`contrast`,`brightness`,`blackPoint`,`whitePoint`,`gamma`,`sharpenAmount`,`sharpenRadius`,`ditherMode`,`ditherLevels`,`builtIn`) " +
                "VALUES (3,'Boox Go Color 7 — Full',1.4,1.15,0.05,0.05,0.95,1.2,0.6,1,'NONE',16,1)",
        )
    }
}

/**
 * v11 → v12: novel_progress table (novel xpointer progress, offline-first).
 *
 * **Non-destructive:** ONLY a NEW table is created — no existing table is
 * touched (no `ALTER`, no `DROP`, no recreate needed, because there is no
 * existing data in this table). The `CREATE TABLE` mirrors exactly the schema generated
 * by the entity (composite PK `sourceId`+`bookId`, no column `DEFAULT`s),
 * so Room's schema validation after the migration passes cleanly and
 * `fallbackToDestructiveMigration` does NOT kick in (that would delete the whole DB).
 */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `novel_progress` (
                `sourceId` INTEGER NOT NULL,
                `bookId` TEXT NOT NULL,
                `anchor` TEXT NOT NULL,
                `fraction` REAL NOT NULL,
                `dirty` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`sourceId`, `bookId`)
            )""",
        )
    }
}

/**
 * v12 → v13: source kind per server connection. **Additive** — `ALTER ADD COLUMN` with
 * `DEFAULT 'KOMGA'`, exactly matching `@ColumnInfo(defaultValue = "KOMGA")` on [ServerEntity.kind],
 * so Room's schema validation passes cleanly and `fallbackToDestructiveMigration` does NOT kick in.
 * Existing connections (Komga) thus keep their encrypted credentials — no recreate, no wipe.
 */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `server` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'KOMGA'")
    }
}

/** v13 → v14: collections (user-curated work lists) + members + sync links. */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `collections` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `kind` TEXT NOT NULL
            )""",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `collection_members` (
                `rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `collectionId` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `remoteId` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `position` INTEGER NOT NULL
            )""",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_collection_members_collectionId` ON `collection_members` (`collectionId`)",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `collection_sync_links` (
                `collectionId` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `remoteCollectionId` TEXT,
                `status` TEXT NOT NULL,
                `dirty` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`collectionId`, `sourceId`)
            )""",
        )
    }
}

/** v14 → v15: extras columns (Keystore-encrypted JSON blob) for plugin source config. */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `server` ADD COLUMN `extrasCiphertext` TEXT")
        db.execSQL("ALTER TABLE `server` ADD COLUMN `extrasIv` TEXT")
    }
}

/**
 * v15 → v16: `pluginPackage` column on `color_profiles` (preset plugin origin, type c).
 * **Additive & non-destructive** — nullable `ALTER ADD COLUMN` without default, exactly matching
 * `ColorProfileEntity.pluginPackage: String? = null` (no `@ColumnInfo(defaultValue=…)`), so
 * Room's schema validation passes cleanly and `fallbackToDestructiveMigration` does NOT kick in.
 * Existing profiles (built-ins/custom) keep NULL. `seedColorProfiles` remains untouched.
 */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `pluginPackage` TEXT")
    }
}

/**
 * v16 → v17: `plugin_repos` table (user-added plugin repo URLs). **Non-destructive** —
 * pure `CREATE TABLE` (+ unique index on `url`), no existing data, no `ALTER`. The schema mirrors
 * exactly what the entity generates, so Room validation passes cleanly and `fallbackToDestructiveMigration`
 * does NOT kick in. The official repo is NOT a row here (code constant + settings toggle).
 */
val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `plugin_repos` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL, `name` TEXT)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_plugin_repos_url` ON `plugin_repos` (`url`)")
    }
}

/**
 * v17 → v18: `reading_session` table (local reading-session log for reading stats).
 * **Non-destructive** — pure `CREATE TABLE`, no existing data, no `ALTER`, no recreate.
 * The schema mirrors exactly what the entity generates (autoGenerate PK →
 * `INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL`, non-null columns → `… NOT NULL`), so Room
 * validation passes cleanly and `fallbackToDestructiveMigration` does NOT kick in (that would delete the whole
 * DB). No server sync — the table stays purely local.
 */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reading_session` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`readerKind` TEXT NOT NULL, " +
                "`bookRemoteId` TEXT NOT NULL, " +
                "`sourceId` INTEGER NOT NULL, " +
                "`startTs` INTEGER NOT NULL, " +
                "`durationMs` INTEGER NOT NULL)",
        )
    }
}

/**
 * v18 → v19: `novel_bookmark` table (local novel bookmarks, never synced).
 * **Non-destructive** — pure `CREATE TABLE` (+ index on `sourceId`/`bookId`), no
 * existing data, no `ALTER`. The schema (incl. index name) mirrors exactly what the entity
 * generates, so Room validation passes cleanly and `fallbackToDestructiveMigration`
 * does NOT kick in (that would delete the whole DB).
 */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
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
    }
}

/**
 * v19 → v20: per-bookmark marker style + color on `novel_bookmark`.
 *
 * Two `ALTER ADD COLUMN … NOT NULL DEFAULT …`; the defaults ('FLAG', -16777216 = opaque black)
 * MUST equal the [NovelBookmarkEntity] `@ColumnInfo(defaultValue=…)` verbatim, otherwise Room's
 * post-migration schema validation fails and `fallbackToDestructiveMigration` wipes the whole DB
 * (see room-migration-destructive-pitfall). The final UPDATE preserves the *prior* look of
 * existing bookmarks: before v20 the marker style was a single global setting
 * (`bookmark_marker_style`, default UNDERLINE), so seed each existing row with that value
 * instead of the new per-bookmark FLAG default.
 */
val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `novel_bookmark` ADD COLUMN `markerStyle` TEXT NOT NULL DEFAULT 'FLAG'")
        db.execSQL("ALTER TABLE `novel_bookmark` ADD COLUMN `color` INTEGER NOT NULL DEFAULT -16777216")
        db.execSQL(
            "UPDATE `novel_bookmark` SET `markerStyle` = " +
                "COALESCE((SELECT `value` FROM `settings` WHERE `key` = 'bookmark_marker_style'), 'UNDERLINE')",
        )
    }
}

/** v20 -> v21: series_auto_types (detected content-type suggestion per series). */
val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `series_auto_types` (
                `sourceId` INTEGER NOT NULL,
                `seriesRemoteId` TEXT NOT NULL,
                `contentType` TEXT NOT NULL,
                `detectorVersion` INTEGER NOT NULL,
                PRIMARY KEY(`sourceId`, `seriesRemoteId`)
            )""".trimIndent(),
        )
    }
}

/** v21 -> v22: offline metadata cached on the downloads row (band number + series summary/status/genres),
 *  so a downloaded series shows its description and the correct volume order offline. All nullable,
 *  no DEFAULT — matches the nullable entity fields, so no destructive recreate. */
val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `downloads` ADD COLUMN `number` TEXT")
        db.execSQL("ALTER TABLE `downloads` ADD COLUMN `seriesSummary` TEXT")
        db.execSQL("ALTER TABLE `downloads` ADD COLUMN `seriesStatus` TEXT")
        db.execSQL("ALTER TABLE `downloads` ADD COLUMN `seriesGenres` TEXT")
    }
}

/**
 * Fresh install: Room creates the tables directly from the entities — the migration does
 * NOT run then. So seed the built-in profiles here.
 */
val SEED_CALLBACK = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        seedColorProfiles(db)
    }

    /**
     * Self-healing: fires on every open. If the profile table is empty (e.g. because an
     * earlier buggy build triggered a destructive migration — onCreate then does not
     * run), the built-ins are seeded again. Prevents an empty profile list.
     */
    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        val isEmpty = db.query("SELECT COUNT(*) FROM `color_profiles`").use { c ->
            c.moveToFirst() && c.getInt(0) == 0
        }
        if (isEmpty) seedColorProfiles(db)
    }
}
