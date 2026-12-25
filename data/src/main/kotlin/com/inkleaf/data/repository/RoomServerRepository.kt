package com.inkleaf.data.repository

import com.inkleaf.data.db.ServerDao
import com.inkleaf.data.db.ServerEntity
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.data.security.KeystoreCredentialStore.CipherBlob
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Room-backed implementation of [ServerRepository]. **Multiple** connections at once
 * (several Komga, OPDS, later plugin servers — arbitrarily mixed), each with its own rowid.
 *
 * Credentials (API key, password) are stored AES/GCM-encrypted as blobs directly in the
 * server table. The AndroidKeyStore key survives app updates — so the
 * credentials survive an `adb install -r` too.
 */
class RoomServerRepository(
    private val dao: ServerDao,
    private val credentialStore: KeystoreCredentialStore,
) : ServerRepository {

    override val configs: Flow<List<ServerConfig>> = dao.observeAll().map { list ->
        list.map { it.toConfig() }
    }

    override val config: Flow<ServerConfig?> = configs.map { it.firstOrNull() }

    override suspend fun save(config: ServerConfig) {
        val apiBlob = config.apiKey?.takeIf { it.isNotBlank() }?.let { credentialStore.encrypt(it) }
        val pwBlob = config.password?.takeIf { it.isNotBlank() }?.let { credentialStore.encrypt(it) }
        // Empty extras → both columns null; otherwise JSON blob Keystore-encrypted (like apiKey).
        val extrasBlob = if (config.extras.isEmpty()) null
        else credentialStore.encrypt(Json.encodeToString(config.extras))
        // New connection (id == 0) gets the next free rowid; an existing one is replaced.
        val id = if (config.id != 0L) config.id else dao.maxId() + 1
        dao.save(
            ServerEntity(
                id = id,
                name = config.name,
                baseUrl = config.baseUrl,
                kind = config.kind.name,
                username = config.username,
                apiKeyCiphertext = apiBlob?.ciphertext,
                apiKeyIv = apiBlob?.iv,
                passwordCiphertext = pwBlob?.ciphertext,
                passwordIv = pwBlob?.iv,
                extrasCiphertext = extrasBlob?.ciphertext,
                extrasIv = extrasBlob?.iv,
            ),
        )
    }

    override suspend fun remove(id: Long) {
        dao.delete(id)
    }

    override suspend fun clear() {
        dao.clear()
    }

    private fun ServerEntity.toConfig() = ServerConfig(
        id = id,
        name = name,
        baseUrl = baseUrl,
        apiKey = decryptIfPresent(apiKeyCiphertext, apiKeyIv),
        username = username,
        password = decryptIfPresent(passwordCiphertext, passwordIv),
        kind = runCatching { SourceKind.valueOf(kind) }.getOrDefault(SourceKind.KOMGA),
        extras = decryptExtras(extrasCiphertext, extrasIv),
    )

    private fun decryptIfPresent(ciphertext: String?, iv: String?): String? {
        if (ciphertext == null || iv == null) return null
        val result = credentialStore.decrypt(CipherBlob(ciphertext, iv))
        return result?.takeIf { it.isNotBlank() }
    }

    /**
     * Decrypts the extras JSON blob and deserializes it to [Map<String, String>].
     * Returns an empty map when no extras are present or decryption
     * fails (legacy data has null in both columns).
     */
    private fun decryptExtras(ciphertext: String?, iv: String?): Map<String, String> {
        val json = decryptIfPresent(ciphertext, iv) ?: return emptyMap()
        return runCatching { Json.decodeFromString<Map<String, String>>(json) }.getOrDefault(emptyMap())
    }
}
