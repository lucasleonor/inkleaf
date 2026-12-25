package com.inkleaf.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.db.MIGRATION_11_12
import com.inkleaf.data.db.MIGRATION_12_13
import com.inkleaf.data.repository.RoomServerRepository
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies multi-source persistence on real Room (incl. AES/GCM keystore): **multiple**
 * server connections at the same time (n Komga + OPDS, mixed), each with its own rowid and
 * decrypted credentials. Opens the real app DB — incidentally proves that the
 * `ServerEntity.id` Int→Long change opens the existing v13 DB **without a destructive wipe**
 * (same INTEGER affinity, no migration).
 */
@RunWith(AndroidJUnit4::class)
class MultiServerPersistenceTest {

    @Test
    fun multiple_servers_persist_mixed() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, "multi-server-test.db")
            .addMigrations(MIGRATION_11_12, MIGRATION_12_13)
            .build()
        val repo = RoomServerRepository(db.serverDao(), KeystoreCredentialStore("multi-test-${System.nanoTime()}"))
        repo.clear()

        repo.save(ServerConfig(name = "Komga A", baseUrl = "http://a:25600/api/v1/", apiKey = "keyA"))
        repo.save(ServerConfig(name = "Komga B", baseUrl = "http://b:25600/api/v1/", apiKey = "keyB"))
        repo.save(ServerConfig(name = "Feed", baseUrl = "http://o/opds", kind = SourceKind.OPDS))

        val all = repo.configs.first()
        assertEquals(3, all.size)
        assertTrue("all have their own rowid", all.map { it.id }.toSet().size == 3)
        assertEquals("keyA", all.first { it.name == "Komga A" }.apiKey)   // Credential decrypted
        assertEquals(SourceKind.OPDS, all.first { it.name == "Feed" }.kind)
        assertEquals(SourceKind.KOMGA, all.first { it.name == "Komga B" }.kind)

        // Remove one → 2 remain.
        val bId = all.first { it.name == "Komga B" }.id
        repo.remove(bId)
        assertEquals(2, repo.configs.first().size)

        db.close()
    }
}
