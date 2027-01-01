package com.inkleaf.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Key-Value-Settings (id = Key). */
@Entity(tableName = "settings")
data class SettingEntity(@PrimaryKey val key: String, val value: String)

/**
 * Single server connection (id fixed = 1 in the MVP).
 * Credentials are stored AES/GCM-encrypted (Keystore key) directly in this table:
 * *ciphertext* and *IV* as Base64 strings. Plaintext never leaves the Keystore boundary.
 */
@Entity(tableName = "server")
data class ServerEntity(
    // Rowid (Long). Formerly fixed 1 (single server); now multiple connections. Int->Long has the
    // same INTEGER affinity in SQLite -> NO schema change, no migration needed.
    @PrimaryKey val id: Long = 0,
    val name: String,
    val baseUrl: String,
    /** Source kind (`SourceKind` name: "KOMGA" | "OPDS" | ...); default KOMGA for existing data. */
    @ColumnInfo(defaultValue = "KOMGA") val kind: String = "KOMGA",
    val username: String? = null,
    /** Base64-encoded AES/GCM ciphertext of the API key, or null when not set. */
    val apiKeyCiphertext: String? = null,
    /** Base64-encoded IV (nonce) for the API key ciphertext. */
    val apiKeyIv: String? = null,
    /** Base64-encoded AES/GCM ciphertext of the password, or null when not set. */
    val passwordCiphertext: String? = null,
    /** Base64-encoded IV (nonce) for the password ciphertext. */
    val passwordIv: String? = null,
    /** Base64-encoded AES/GCM ciphertext of the extras JSON blob, or null when empty. */
    val extrasCiphertext: String? = null,
    /** Base64-encoded IV (nonce) for the extras ciphertext. */
    val extrasIv: String? = null,
)

/** Nutzer-definierte App-Bibliothek. [sources] kodiert (siehe ShelfSourceCodec). */
@Entity(tableName = "shelves")
data class ShelfEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sources: String,
    val defaultContentType: String? = null,
)

/**
 * Manually assigned content type of a work (series). Cross-source via
 * [sourceId] + [seriesRemoteId]. [contentType] is a [com.inkleaf.domain.model.ContentType] name.
 */
@Entity(tableName = "series_overrides", primaryKeys = ["sourceId", "seriesRemoteId"])
data class SeriesOverrideEntity(
    val sourceId: Long,
    val seriesRemoteId: String,
    val contentType: String,
)

/**
 * A series the user added to their curated library. Cross-source via
 * [sourceId] + [seriesRemoteId]; [title] is cached so the entry survives source
 * disconnects (StubSource pattern). [addedAt] is epoch millis and powers the
 * "recently added" sort order.
 */
@Entity(tableName = "library_series", primaryKeys = ["sourceId", "seriesRemoteId"])
data class LibrarySeriesEntity(
    val sourceId: Long,
    val seriesRemoteId: String,
    val title: String,
    val addedAt: Long,
)

/**
 * Auto-detected content-type suggestion of a series (pixel heuristic). Separate from
 * [SeriesOverrideEntity]: a heuristic guess the user/server/library all outrank.
 * [contentType] is a [com.inkleaf.domain.model.ContentType] name; [detectorVersion]
 * makes re-detection idempotent across algorithm bumps.
 */
@Entity(tableName = "series_auto_types", primaryKeys = ["sourceId", "seriesRemoteId"])
data class SeriesAutoTypeEntity(
    val sourceId: Long,
    val seriesRemoteId: String,
    val contentType: String,
    val detectorVersion: Int,
)

/**
 * Local reading progress per book (offline-first). [dirty] = not yet pushed to the server.
 * Merged with the server state (higher page wins, no regress).
 */
@Entity(
    tableName = "read_progress",
    indices = [Index(value = ["sourceId", "seriesRemoteId"])],
)
data class ReadProgressEntity(
    @PrimaryKey val bookRemoteId: String,
    val sourceId: Long,
    val page: Int,
    val completed: Boolean,
    val totalPages: Int,
    val dirty: Boolean,
    val updatedAt: Long,
    /** Series the book belongs to; null = legacy row (v23 and earlier), backfilled from downloads where possible. */
    val seriesRemoteId: String? = null,
)

/**
 * Local novel reading progress (ReaderKind.NOVEL, crengine reflow). Cross-source
 * via [sourceId] + [bookId]. The [anchor] (crengine XPointer) is the **exact**,
 * font- and viewport-independent reading position for resuming on the same device;
 * [fraction] (0.0..1.0) is the coarse share for the cross-device %-sync to Komga.
 * [dirty] = changed locally, not yet pushed to the server.
 */
@Entity(tableName = "novel_progress", primaryKeys = ["sourceId", "bookId"])
data class NovelProgressEntity(
    val sourceId: Long,
    val bookId: String,
    val anchor: String,
    val fraction: Float,
    val dirty: Boolean,
    val updatedAt: Long,
)

/**
 * Local-only in-text bookmark in a reflowable novel ([NovelBookmarkEntity] mirrors
 * [com.inkleaf.domain.model.NovelBookmark]). Never synced. Scoped per [sourceId] +
 * [bookId]; [xpointer] is the crengine xpointer, [snippet] the captured surrounding text.
 */
@Entity(
    tableName = "novel_bookmark",
    indices = [Index(value = ["sourceId", "bookId"])],
)
data class NovelBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val bookId: String,
    val xpointer: String,
    val number: Int,
    val label: String?,
    val snippet: String,
    val createdAt: Long,
    // defaultValue MUST match the MIGRATION_19_20 ALTER defaults verbatim, else Room's
    // schema validation fails and fallbackToDestructiveMigration wipes the DB
    // (see room-migration-destructive-pitfall). "-16777216" == 0xFF000000 (opaque black).
    @ColumnInfo(defaultValue = "FLAG") val markerStyle: String = "FLAG",
    @ColumnInfo(defaultValue = "-16777216") val color: Int = 0xFF000000.toInt(),
)

/** Lokal gespeichertes Buch (Download-Eintrag). */
@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val bookRemoteId: String,
    val sourceId: Long,
    val seriesRemoteId: String,
    val title: String,
    val format: String,
    val localPath: String,
    val totalPages: Int,
    val seriesTitle: String = "",
    val seriesCoverUrl: String? = null,
    /** Volume number for offline sorting; null = unknown (before migration 21->22). */
    val number: String? = null,
    /** Offline series metadata (migration 21->22); `genres` newline-separated (tags without newlines). */
    val seriesSummary: String? = null,
    val seriesStatus: String? = null,
    val seriesGenres: String? = null,
)

/** Persistiertes E-Ink-Farbfilter-Profil. */
@Entity(tableName = "color_profiles")
data class ColorProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    val blackPoint: Float = 0f,
    val whitePoint: Float = 1f,
    val gamma: Float = 1f,
    val sharpenAmount: Float = 0f,
    val sharpenRadius: Int = 1,
    val ditherMode: String = "NONE",
    val ditherLevels: Int = 16,
    val builtIn: Boolean,
    val pluginPackage: String? = null,
)

/** User-added plugin repository (URL + optional name). */
@Entity(tableName = "plugin_repos", indices = [Index(value = ["url"], unique = true)])
data class PluginRepoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val name: String? = null,
)

/**
 * One finished reading session (append-only log). [readerKind] is a
 * [com.inkleaf.domain.model.ReaderKind] name; time aggregates are derived from these rows.
 * Local-only - never synced to a server.
 */
@Entity(tableName = "reading_session")
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val readerKind: String,
    val bookRemoteId: String,
    val sourceId: Long,
    val startTs: Long,
    val durationMs: Long,
)
