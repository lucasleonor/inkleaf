package com.inkleaf.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.db.SEED_CALLBACK
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the fresh-install seeding (onCreate callback): a fresh DB gets the
 * three built-in profiles and the active pointer to the Go-7 profile — without any
 * migration running. Covers the realistic new-install path; the seed SQL
 * is shared with the v6→v7 migration.
 */
@RunWith(AndroidJUnit4::class)
class ColorProfileSeedTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).addCallback(SEED_CALLBACK).allowMainThreadQueries().build()
    }

    @After
    fun teardown() = db.close()

    @Test
    fun freshInstall_seedetBuiltInProfileUndAktivenPointer() = runBlocking {
        val profiles = db.colorProfileDao().observeAll().first()
        assertEquals(3, profiles.size)
        assertTrue(profiles.any { it.name == "Boox Go Color 7 Gen2" && it.builtIn })
        assertTrue(profiles.any { it.name == "Off" && it.builtIn })
        assertEquals("2", db.settingsDao().observe("active_color_profile_id").first())
    }

    @Test
    fun freshInstall_containsDemoBuiltinFull() = runBlocking {
        val all = db.colorProfileDao().observeAll().first()
        val full = all.firstOrNull { it.name == "Boox Go Color 7 — Full" }
        assertTrue(full != null && full.builtIn)
        assertEquals(1.2f, full!!.gamma, 0.0001f)
        assertTrue(full.sharpenAmount > 0f)
    }
}
