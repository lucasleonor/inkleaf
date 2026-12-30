package com.inkleaf.data.security

import android.content.Context
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

/**
 * Stores secrets in EncryptedSharedPreferences, encrypted with an Android Keystore MasterKey (AES256-GCM).
 * Plaintext secrets never exist on disk.
 *
 * Robustness: When the keyset is corrupt at startup (e.g., after a Keystore reset
 * or incomplete migration), the prefs file is deleted and recreated once. If that also fails,
 * the store falls back to a pure **in-memory store** (secrets only in RAM for the session) — 
 * credentials are **never written unencrypted** to disk. The app does not crash; the user may need to log in again.
 */
class EncryptedCredentialStore(
    private val context: Context,
    private val prefsFileName: String = "inkleaf-secrets",
) : CredentialStore {

    init {
        val sharedPrefsDir = File(context.filesDir.parent, "shared_prefs")
        val result = LegacySecretsPrefsMigration.migrate(sharedPrefsDir)
        when (result) {
            is LegacySecretsPrefsMigration.MigrationResult.Migrated -> Log.i("EncryptedCredentialStore", "Legacy secrets migrated successfully")
            is LegacySecretsPrefsMigration.MigrationResult.AlreadyPresent -> Log.i("EncryptedCredentialStore", "Legacy secrets already migrated; new file present")
            is LegacySecretsPrefsMigration.MigrationResult.NotNeeded -> Log.i("EncryptedCredentialStore", "No legacy secrets file found")
            is LegacySecretsPrefsMigration.MigrationResult.Failed -> Log.w("EncryptedCredentialStore", "Failed to migrate legacy secrets: ${result.reason}")
        }
    }

    /** Encrypted prefs, or null if encryption is not available. */
    private val prefs: android.content.SharedPreferences? = openPrefs(isRetry = false)

    /** In-memory fallback when [prefs] is null — never leaves the process. */
    private val memory = mutableMapOf<String, String>()

    private fun openPrefs(isRetry: Boolean): android.content.SharedPreferences? {
        return try {
            EncryptedSharedPreferences.create(
                context,
                prefsFileName,
                MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (e: Exception) {
            if (isRetry) {
                // NO plaintext fallback for secrets — only RAM (no persistence).
                Log.e(TAG, "EncryptedSharedPreferences not available — secrets only in memory (no persistence)", e)
                null
            } else {
                Log.w(TAG, "Keyset corrupt — deleting prefs file and attempting recreation", e)
                deletePrefsFile()
                openPrefs(isRetry = true)
            }
        }
    }

    private fun deletePrefsFile() {
        val prefsFile = File(context.filesDir.parent, "shared_prefs/$prefsFileName.xml")
        if (prefsFile.exists()) prefsFile.delete()
    }

    private fun read(key: String): String? {
        val p = prefs ?: return memory[key]
        return runCatching { p.getString(key, null) }.getOrNull()
    }

    private fun write(key: String, value: String) {
        val p = prefs
        if (p != null) runCatching { p.edit().putString(key, value).commit() }
        else memory[key] = value
    }

    override fun getApiKey(): String? = read(KEY_API)
    override fun setApiKey(value: String) = write(KEY_API, value)

    override fun getPassword(): String? = read(KEY_PASSWORD)
    override fun setPassword(value: String) = write(KEY_PASSWORD, value)

    override fun clear() {
        val p = prefs
        if (p != null) runCatching { p.edit().remove(KEY_API).remove(KEY_PASSWORD).commit() }
        memory.clear()
    }

    private companion object {
        const val TAG = "EncryptedCredentialStore"
        const val KEY_API = "komga_api_key"
        const val KEY_PASSWORD = "komga_password"
    }
}
