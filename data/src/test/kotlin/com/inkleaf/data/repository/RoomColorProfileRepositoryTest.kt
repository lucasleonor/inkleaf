package com.inkleaf.data.repository

import com.inkleaf.data.db.ColorProfileDao
import com.inkleaf.data.db.ColorProfileEntity
import com.inkleaf.data.plugin.ColorPresetImporter
import com.inkleaf.domain.model.ColorProfile
import com.inkleaf.domain.model.DitherMode
import com.inkleaf.plugin.ColorPresetSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** In-memory fake of the DAO — tests the mapping/fallback logic without real Room. */
private class FakeColorProfileDao : ColorProfileDao {
    val rows = MutableStateFlow<List<ColorProfileEntity>>(emptyList())
    override fun observeAll(): Flow<List<ColorProfileEntity>> = rows
    override fun observeById(id: Long): Flow<ColorProfileEntity?> =
        rows.map { list -> list.firstOrNull { it.id == id } }
    override suspend fun upsert(entity: ColorProfileEntity): Long {
        val id = if (entity.id == 0L) (rows.value.maxOfOrNull { it.id } ?: 0L) + 1L else entity.id
        rows.value = rows.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }
    override suspend fun deleteCustom(id: Long) {
        rows.value = rows.value.filterNot { it.id == id && !it.builtIn }
    }
    override suspend fun deleteByPluginPackage(pkg: String) {
        rows.value = rows.value.filterNot { it.pluginPackage == pkg }
    }
}

/** Fake of the active-pointer source. */
private class FakeActivePointer {
    val flow = MutableStateFlow<Long?>(null)
}

class RoomColorProfileRepositoryTest {

    private fun repo(dao: ColorProfileDao, pointer: FakeActivePointer) =
        RoomColorProfileRepository(dao, pointer.flow) { pointer.flow.value = it }

    @Test
    fun `observeActive falls back to OFF when no pointer is set`() = runTest {
        val dao = FakeColorProfileDao()
        dao.rows.value = listOf(ColorProfileEntity(id = 1, name = "Off", saturation = 1f, contrast = 1f, brightness = 0f, builtIn = true))
        val active = repo(dao, FakeActivePointer()).observeActive().first()
        assertEquals(ColorProfile.OFF, active)
    }

    @Test
    fun `observeActive returns the profile for the pointer`() = runTest {
        val dao = FakeColorProfileDao()
        dao.rows.value = listOf(
            ColorProfileEntity(id = 1, name = "Off", saturation = 1f, contrast = 1f, brightness = 0f, builtIn = true),
            ColorProfileEntity(id = 2, name = "Boox Go Color 7 Gen2", saturation = 1.4f, contrast = 1.15f, brightness = 0.05f, builtIn = true),
        )
        val pointer = FakeActivePointer().also { it.flow.value = 2L }
        val active = repo(dao, pointer).observeActive().first()
        assertEquals(2L, active.id)
        assertEquals(1.4f, active.saturation)
    }

    @Test
    fun `observeAll maps entities to domain profiles`() = runTest {
        val dao = FakeColorProfileDao()
        dao.rows.value = listOf(ColorProfileEntity(id = 2, name = "Custom", saturation = 1.2f, contrast = 1.1f, brightness = 0f, builtIn = false))
        val all = repo(dao, FakeActivePointer()).observeAll().first()
        assertEquals(1, all.size)
        assertEquals("Custom", all[0].name)
        assertEquals(false, all[0].builtIn)
    }

    @Test
    fun `upsert and observeAll preserve the phase-2 fields`() = runTest {
        val dao = FakeColorProfileDao()
        val repo = repo(dao, FakeActivePointer())
        val id = repo.upsert(
            ColorProfile(
                id = 0, name = "P2", saturation = 1f, contrast = 1f, brightness = 0f,
                blackPoint = 0.1f, whitePoint = 0.9f, gamma = 1.3f,
                sharpenAmount = 0.5f, sharpenRadius = 2,
                ditherMode = DitherMode.FLOYD_STEINBERG, ditherLevels = 8, builtIn = false,
            ),
        )
        val loaded = repo.observeAll().first().first { it.id == id }
        assertEquals(0.1f, loaded.blackPoint)
        assertEquals(0.9f, loaded.whitePoint)
        assertEquals(1.3f, loaded.gamma)
        assertEquals(0.5f, loaded.sharpenAmount)
        assertEquals(2, loaded.sharpenRadius)
        assertEquals(DitherMode.FLOYD_STEINBERG, loaded.ditherMode)
        assertEquals(8, loaded.ditherLevels)
    }

    @Test
    fun `upsert of a built-in is rejected`() = runTest {
        val dao = FakeColorProfileDao()
        val r = repo(dao, FakeActivePointer())
        try {
            r.upsert(ColorProfile(id = 1, name = "x", saturation = 1f, contrast = 1f, brightness = 0f, builtIn = true))
            kotlin.test.fail("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) { /* erwartet */ }
    }

    @Test
    fun `imported preset lands in the DB and is deletable`() = runTest {
        val dao = FakeColorProfileDao()
        val r = repo(dao, FakeActivePointer())
        val spec = ColorPresetSpec(abiVersion = 1, name = "Kaleido Warm", saturation = 1.3f, contrast = 1.1f, brightness = 0.0f)
        val profile = ColorPresetImporter.toProfileOrNull(spec)!!
        val id = r.upsert(profile)
        assertTrue(id > 0, "upsert must return a valid id")
        val all = r.observeAll().first()
        assertTrue(all.any { it.id == id && it.name == "Kaleido Warm" && !it.builtIn })
        r.delete(id)
        val afterDelete = r.observeAll().first()
        assertTrue(afterDelete.none { it.id == id }, "preset must be gone after delete")
    }
}
