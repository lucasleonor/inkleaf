package com.inkleaf.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.repository.RoomServerRepository
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.domain.repository.ServerConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Persistence roundtrip: proves that a [ServerConfig] written via the encrypted
 * [KeystoreCredentialStore] into Room is read back decrypted and unchanged
 * (protection against the known Room migration/keystore wipe pitfall). Needs NO real server
 * → in-memory DB + unique keystore alias (isolated, does not touch the real app DB) + a
 * constant probe key (not a secret). Therefore always runs, not only with a configured dev-local Komga.
 */
@RunWith(AndroidJUnit4::class)
class SetupServerTest {

    @Test
    fun persists_and_decrypts_server_config() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val store = KeystoreCredentialStore("setup-roundtrip-${System.nanoTime()}")
        val repo = RoomServerRepository(db.serverDao(), store)
        val saved = ServerConfig(
            name = "NAS-Probe",
            baseUrl = "http://example.invalid/api/v1/",
            apiKey = "roundtrip-probe-key-not-a-secret",
        )
        repo.save(saved)
        // Read back decrypted from Room — the whole record must survive the roundtrip.
        val loaded = repo.config.first()!!
        assertEquals(saved.name, loaded.name)
        assertEquals(saved.baseUrl, loaded.baseUrl)
        assertEquals(saved.apiKey, loaded.apiKey)
        assertEquals(saved.kind, loaded.kind)
        db.close()
    }
}
