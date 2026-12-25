package com.inkleaf.domain.repository

import com.inkleaf.domain.model.SourceKind
import kotlinx.coroutines.flow.Flow

/**
 * Persisted server connection. Exactly one in the MVP (null = not configured).
 * Authentication either via [apiKey] or via [username]+[password] — never both at once.
 * [kind] selects the source kind (Komga-REST vs. OPDS feed); default [SourceKind.KOMGA] for
 * Bestandskonfigurationen (migrations-kompatibel).
 */
data class ServerConfig(
    val name: String,
    val baseUrl: String,
    val apiKey: String? = null,
    val username: String? = null,
    val password: String? = null,
    val kind: SourceKind = SourceKind.KOMGA,
    /**
     * Plugin-specific config values (key→value from the plugin's ConfigSchema).
     * Empty for built-in sources (Komga/OPDS). SECRET fields are persisted in :data
     * Keystore-encrypted (like apiKey).
     */
    val extras: Map<String, String> = emptyMap(),
    /**
     * Local database identity of this connection (rowid; 0 = not yet saved).
     * **Not** the `sourceId` — each source derives that from name/kind/url. Used to
     * edit/remove exactly this connection when multiple servers are configured.
     */
    val id: Long = 0,
)

interface ServerRepository {
    /** All configured server connections (several at once possible, mixed source kinds). */
    val configs: Flow<List<ServerConfig>>

    /**
     * First configured connection (or null) — transitional API while individual consumers
     * still think single-source. New consumers use [configs].
     */
    val config: Flow<ServerConfig?>

    /** Adds a connection (id == 0) or updates it (id != 0). */
    suspend fun save(config: ServerConfig)

    /** Removes the connection with this rowid. */
    suspend fun remove(id: Long)

    /** Removes all connections. */
    suspend fun clear()
}
