package com.inkleaf.data.repository

import com.inkleaf.data.db.SettingEntity
import com.inkleaf.data.db.SettingsDao
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.render.NovelFonts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** In-memory fake of SettingsDao - no Room needed (pure unit test). */
private class FakeSettingsDao : SettingsDao {
    private val store = MutableStateFlow<Map<String, String>>(emptyMap())
    override fun observe(key: String): Flow<String?> = store.map { it[key] }
    override suspend fun put(entity: SettingEntity) {
        store.value = store.value + (entity.key to entity.value)
    }
    override suspend fun delete(key: String) {
        store.value = store.value - key
    }
}

class RoomSettingsRepositoryTest {

    @Test
    fun `chapterViewMode defaults to GRID without a set value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals("GRID", repo.chapterViewMode.first())
    }

    @Test
    fun `setChapterViewMode persists and the flow delivers the new value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setChapterViewMode("LIST")
        assertEquals("LIST", repo.chapterViewMode.first())
    }

    @Test
    fun `webtoonNavMode defaults to null (device default) without a set value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals(null, repo.webtoonNavMode.first())
    }

    @Test
    fun `setWebtoonNavMode persists and the flow delivers the new value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setWebtoonNavMode(WebtoonNavMode.SCROLL)
        assertEquals(WebtoonNavMode.SCROLL, repo.webtoonNavMode.first())
    }

    @Test
    fun `setWebtoonNavMode with null clears the key back to the device default`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setWebtoonNavMode(WebtoonNavMode.PAGED)
        assertEquals(WebtoonNavMode.PAGED, repo.webtoonNavMode.first())
        repo.setWebtoonNavMode(null)
        assertEquals(null, repo.webtoonNavMode.first())
    }

    @Test
    fun `novelFontSizeEm defaults to 1_0 without a set value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals(1.0f, repo.novelFontSizeEm.first())
    }

    @Test
    fun `setNovelFontSizeEm persists and the flow delivers the new value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setNovelFontSizeEm(1.4f)
        assertEquals(1.4f, repo.novelFontSizeEm.first())
    }

    @Test
    fun `novelLineHeight defaults to 1_0 without a set value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals(1.0f, repo.novelLineHeight.first())
    }

    @Test
    fun `setNovelLineHeight persists and the flow delivers the new value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setNovelLineHeight(1.5f)
        assertEquals(1.5f, repo.novelLineHeight.first())
    }

    @Test
    fun `novelMarginPreset defaults to NORMAL without a set value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals("NORMAL", repo.novelMarginPreset.first())
    }

    @Test
    fun `setNovelMarginPreset persists and the flow delivers the new value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setNovelMarginPreset("WIDE")
        assertEquals("WIDE", repo.novelMarginPreset.first())
    }

    @Test
    fun `novelFontFamily default ist der registrierte Familienname DejaVu Sans`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals(NovelFonts.DEFAULT, repo.novelFontFamily.first())
        assertEquals("DejaVu Sans", repo.novelFontFamily.first())
    }

    @Test
    fun `setNovelFontFamily persistiert und Flow liefert neuen Wert`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setNovelFontFamily("Literata")
        assertEquals("Literata", repo.novelFontFamily.first())
    }

    @Test
    fun `novelTextAlign default ist JUSTIFY ohne gesetzten Wert`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals("JUSTIFY", repo.novelTextAlign.first())
    }

    @Test
    fun `setNovelTextAlign persistiert und Flow liefert neuen Wert`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setNovelTextAlign("LEFT")
        assertEquals("LEFT", repo.novelTextAlign.first())
    }

    @Test
    fun `novelHyphenationLang default ist auto ohne gesetzten Wert`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals("auto", repo.novelHyphenationLang.first())
    }

    @Test
    fun `setNovelHyphenationLang persistiert und Flow liefert neuen Wert`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setNovelHyphenationLang("de")
        assertEquals("de", repo.novelHyphenationLang.first())
    }

    @Test fun `novel hyphenation defaults to auto when unset`() = runTest {
        assertEquals("auto", RoomSettingsRepository(FakeSettingsDao()).novelHyphenationLang.first())
    }

    @Test
    fun `libraryGridZoom default is 1_0f without a set value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals(1.0f, repo.libraryGridZoom.first())
    }

    @Test
    fun `setLibraryGridZoom persists and Flow delivers new value`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setLibraryGridZoom(1.4f)
        assertEquals(1.4f, repo.libraryGridZoom.first())
    }

    @Test fun `comicUseMlDetection defaults true and round-trips`() = runTest {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals(true, repo.comicUseMlDetection.first())   // default true (key missing)
        repo.setComicUseMlDetection(false)
        assertEquals(false, repo.comicUseMlDetection.first())
        repo.setComicUseMlDetection(true)
        assertEquals(true, repo.comicUseMlDetection.first())
    }

    @Test fun `mangaSpreadMode falls back to the legacy paged_spread_mode key`() = runTest {
        val dao = FakeSettingsDao()
        dao.put(SettingEntity("paged_spread_mode", "ON"))
        val repo = RoomSettingsRepository(dao)
        assertEquals("ON", repo.mangaSpreadMode.first())
        repo.setMangaSpreadMode("OFF") // per-type key wins over the legacy value
        assertEquals("OFF", repo.mangaSpreadMode.first())
    }

    @Test fun `mangaSpreadOffset falls back to the legacy paged_spread_offset key`() = runTest {
        val dao = FakeSettingsDao()
        dao.put(SettingEntity("paged_spread_offset", "false"))
        val repo = RoomSettingsRepository(dao)
        assertEquals(false, repo.mangaSpreadOffset.first())
    }

    @Test fun `comicGuidedPanelOverlay falls back to the legacy guided_panel_overlay key`() = runTest {
        val dao = FakeSettingsDao()
        dao.put(SettingEntity("guided_panel_overlay", "true"))
        val repo = RoomSettingsRepository(dao)
        assertEquals(true, repo.comicGuidedPanelOverlay.first())
        repo.setComicGuidedPanelOverlay(false)
        assertEquals(false, repo.comicGuidedPanelOverlay.first())
    }
}
