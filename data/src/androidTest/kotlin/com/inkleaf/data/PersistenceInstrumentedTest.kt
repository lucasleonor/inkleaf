package com.inkleaf.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.repository.RoomServerRepository
import com.inkleaf.data.repository.RoomSettingsRepository
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.domain.repository.ServerConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistenceInstrumentedTest {

    private lateinit var db: AppDatabase

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
    }
    @After fun teardown() = db.close()

    @Test fun server_is_saved_and_read() = runTest {
        val store = KeystoreCredentialStore("test-cred-key-${System.nanoTime()}")
        val repo = RoomServerRepository(db.serverDao(), store)
        assertNull(repo.config.first())
        repo.save(ServerConfig(name = "NAS", baseUrl = "https://nas.local/api/v1/", apiKey = "secret"))
        val loaded = repo.config.first()!!
        assertEquals("NAS", loaded.name)
        assertEquals("secret", loaded.apiKey)
        // Secret must NOT be stored in plaintext in the Room entity:
        val entity = db.serverDao().observeAll().first().first()
        assertNull("Plaintext API key must not be in Room", entity.apiKeyCiphertext?.takeIf { it == "secret" })
        assert(entity.apiKeyCiphertext != null) { "Ciphertext must be persisted in Room" }
        repo.clear()
        assertNull(repo.config.first())
    }

    @Test fun server_with_username_password_is_saved_and_read() = runTest {
        val store = KeystoreCredentialStore("test-cred-key-${System.nanoTime()}")
        val repo = RoomServerRepository(db.serverDao(), store)
        assertNull(repo.config.first())
        repo.save(ServerConfig(name = "Home server", baseUrl = "https://home.local/api/v1/", username = "admin", password = "s3cret"))
        val loaded = repo.config.first()!!
        assertEquals("Home server", loaded.name)
        assertEquals("admin", loaded.username)
        assertEquals("s3cret", loaded.password)
        assertNull(loaded.apiKey)
        // Password ciphertext must be in Room:
        val entity = db.serverDao().observeAll().first().first()
        assert(entity.passwordCiphertext != null) { "Password ciphertext must be persisted in Room" }
        assertNull("Plaintext password must not be in Room", entity.passwordCiphertext?.takeIf { it == "s3cret" })
        repo.clear()
        assertNull(repo.config.first())
    }

    @Test fun settings_defaults_and_overwrite() = runTest {
        val repo = RoomSettingsRepository(db.settingsDao())
        assertEquals("SYSTEM", repo.themeMode.first())
        assertEquals("de", repo.language.first())
        repo.setThemeMode("DARK")
        repo.setLanguage("en")
        assertEquals("DARK", repo.themeMode.first())
        assertEquals("en", repo.language.first())
    }

    @Test fun download_dir_set_and_reset() = runTest {
        val repo = RoomSettingsRepository(db.settingsDao())
        assertNull(repo.downloadDir.first())
        repo.setDownloadDir("content://com.android.externalstorage/tree/primary%3ADownloads")
        assertEquals(
            "content://com.android.externalstorage/tree/primary%3ADownloads",
            repo.downloadDir.first(),
        )
        repo.setDownloadDir(null)
        assertNull(repo.downloadDir.first())
    }
}
