package com.inkleaf.ui.slots

import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * The UI slot seam is the counterpart to the theme pack seam ([com.inkleaf.ui.theme.UiPack]),
 * one level deeper: not *how* the look (color/typography/tokens), but *which component* fills an
 * addressable chrome region. Built regions: **header** (first) + **homeHeader** (second)
 * + **dialog** (third) + **settings** (fourth) + **tiles** (fifth) + **overlay** (sixth) +
 * **detail** (seventh: the full-screen detail scaffold) + **readerChrome** (eighth: the whole reader scaffold).
 *
 * Tested is the **resolution logic** [UiSlots.resolve] as a pure function over nullable
 * references: a missing slot falls back to the passed default slots (never `null`, analogous to
 * `StubSource`), a supplied one overrides the default. In A1 the defaults are supplied by the host
 * (app `DefaultSlots`) — the Onyx look couples to app-i18n/-components and therefore does not live in the
 * `:ui-api` module. This test therefore works with **trivial fake slots** instead of the real ones
 * Renderern.
 *
 * Deliberately via **referential identity** (`assertSame`), not content equality: a
 * `@Composable` lambda has no reliable `equals` semantics (the Compose compiler transforms
 * it), but the resolver passes the **reference** through unchanged — exactly that is testable and
 * meaningful here.
 */
class SlotFallbackTest {

    // Trivial, uniquely identifiable fake default slots (instead of the app-coupled DefaultSlots).
    private val fakeHeader: HeaderSlot = { _ -> }
    private val fakeHomeHeader: HomeHeaderSlot = { _ -> }
    private val fakeDialog: DialogSlot = { _ -> }
    private val fakeSettings: SettingsSlot = { _ -> }
    private val fakeTiles: TilesSlot = { _, _ -> }
    private val fakeOverlay: OverlaySlot = { _ -> }
    private val fakeDetail: DetailSlot = { _ -> }
    private val fakeReaderChrome: ReaderChromeSlot = { _ -> }

    private val fakeDefaults = ResolvedSlots(
        headerSlot = fakeHeader,
        homeHeader = fakeHomeHeader,
        dialog = fakeDialog,
        settings = fakeSettings,
        tiles = fakeTiles,
        overlay = fakeOverlay,
        detail = fakeDetail,
        readerChrome = fakeReaderChrome,
    )

    @Test
    fun `missing header slot falls back to the default pack`() {
        val pack = UiSlotPack(header = null)

        val resolved = UiSlots.resolve(pack, fakeDefaults)

        assertSame(fakeHeader, resolved.headerSlot)
    }

    @Test
    fun `supplied slot overrides the default`() {
        val custom: HeaderSlot = { _ -> }

        val resolved = UiSlots.resolve(UiSlotPack(header = custom), fakeDefaults)

        assertSame(custom, resolved.headerSlot)
    }

    @Test
    fun `missing homeHeader slot falls back to the default pack`() {
        val pack = UiSlotPack(homeHeader = null)

        val resolved = UiSlots.resolve(pack, fakeDefaults)

        assertSame(fakeHomeHeader, resolved.homeHeader)
    }

    @Test
    fun `supplied homeHeader slot overrides the default`() {
        val custom: HomeHeaderSlot = { _ -> }

        val resolved = UiSlots.resolve(UiSlotPack(homeHeader = custom), fakeDefaults)

        assertSame(custom, resolved.homeHeader)
    }

    @Test
    fun `missing dialog slot falls back to the default pack`() {
        val pack = UiSlotPack(dialog = null)

        val resolved = UiSlots.resolve(pack, fakeDefaults)

        assertSame(fakeDialog, resolved.dialog)
    }

    @Test
    fun `supplied dialog slot overrides the default`() {
        val custom: DialogSlot = { _ -> }

        val resolved = UiSlots.resolve(UiSlotPack(dialog = custom), fakeDefaults)

        assertSame(custom, resolved.dialog)
    }

    @Test
    fun `missing settings slot falls back to the default pack`() {
        val pack = UiSlotPack(settings = null)

        val resolved = UiSlots.resolve(pack, fakeDefaults)

        assertSame(fakeSettings, resolved.settings)
    }

    @Test
    fun `supplied settings slot overrides the default`() {
        val custom: SettingsSlot = { _ -> }

        val resolved = UiSlots.resolve(UiSlotPack(settings = custom), fakeDefaults)

        assertSame(custom, resolved.settings)
    }

    @Test
    fun `missing tiles slot falls back to the default pack`() {
        val pack = UiSlotPack(tiles = null)

        val resolved = UiSlots.resolve(pack, fakeDefaults)

        assertSame(fakeTiles, resolved.tiles)
    }

    @Test
    fun `supplied tiles slot overrides the default`() {
        val custom: TilesSlot = { _, _ -> }

        val resolved = UiSlots.resolve(UiSlotPack(tiles = custom), fakeDefaults)

        assertSame(custom, resolved.tiles)
    }

    @Test
    fun `missing overlay slot falls back to the default pack`() {
        val pack = UiSlotPack(overlay = null)

        val resolved = UiSlots.resolve(pack, fakeDefaults)

        assertSame(fakeOverlay, resolved.overlay)
    }

    @Test
    fun `supplied overlay slot overrides the default`() {
        val custom: OverlaySlot = { _ -> }

        val resolved = UiSlots.resolve(UiSlotPack(overlay = custom), fakeDefaults)

        assertSame(custom, resolved.overlay)
    }

    @Test
    fun `missing detail slot falls back to the default pack`() {
        val pack = UiSlotPack(detail = null)

        val resolved = UiSlots.resolve(pack, fakeDefaults)

        assertSame(fakeDetail, resolved.detail)
    }

    @Test
    fun `supplied detail slot overrides the default`() {
        val custom: DetailSlot = { _: DetailScaffoldState -> }

        val resolved = UiSlots.resolve(UiSlotPack(detail = custom), fakeDefaults)

        assertSame(custom, resolved.detail)
    }

    @Test
    fun `missing readerChrome slot falls back to the default pack`() {
        val pack = UiSlotPack(readerChrome = null)

        val resolved = UiSlots.resolve(pack, fakeDefaults)

        assertSame(fakeReaderChrome, resolved.readerChrome)
    }

    @Test
    fun `supplied readerChrome slot overrides the default`() {
        val custom: ReaderChromeSlot = { _: ReaderScaffoldState -> }

        val resolved = UiSlots.resolve(UiSlotPack(readerChrome = custom), fakeDefaults)

        assertSame(custom, resolved.readerChrome)
    }
}
