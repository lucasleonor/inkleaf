package com.komgareader.ui.slots

import androidx.compose.ui.graphics.Color
import com.komgareader.ui.shell.AppShellState
import com.komgareader.ui.shell.ShellDestinationId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Source-level growth guard for the `:ui-api` capability surfaces (see `ui-api/COMPAT.md`). These are
 * not frozen (no external code pack links them yet), but they keep growing, and the growth must stay
 * **additive**: append a new parameter at the end, with a default, never reorder/remove/rename.
 *
 * Each test constructs a surface with **all** its parameters named (a tripwire: a rename/remove/reorder
 * breaks compilation loudly) and — for the all-optional packs — proves the no-arg construction still
 * works and the defaults hold (adding a non-default parameter would break that). This is the cheap
 * hardening R7 asks for; the reflection binary-compat guards come with the freeze (first external code
 * pack), per COMPAT.md.
 */
class ContractGrowthGuardTest {

    private val header: HeaderSlot = { _ -> }
    private val homeHeader: HomeHeaderSlot = { _ -> }
    private val dialog: DialogSlot = { _ -> }
    private val settings: SettingsSlot = { _ -> }
    private val tiles: TilesSlot = { _, _ -> }
    private val overlay: OverlaySlot = { _ -> }
    private val detail: DetailSlot = { _ -> }
    private val readerChrome: ReaderChromeSlot = { _ -> }

    @Test
    fun `UiSlotPack names all eight regions`() {
        // Tripwire: renaming/removing/reordering a region param breaks this construction.
        val pack = UiSlotPack(
            header = header,
            homeHeader = homeHeader,
            dialog = dialog,
            settings = settings,
            tiles = tiles,
            overlay = overlay,
            detail = detail,
            readerChrome = readerChrome,
        )
        assertSame(header, pack.header)
        assertSame(readerChrome, pack.readerChrome)
    }

    @Test
    fun `UiSlotPack stays all-optional (additive-with-default)`() {
        // A subset pack must construct with zero args and default every region to null. Adding a
        // non-default region would break this — the signal to append with `= null` instead.
        val empty = UiSlotPack()
        assertNull(empty.header)
        assertNull(empty.homeHeader)
        assertNull(empty.dialog)
        assertNull(empty.settings)
        assertNull(empty.tiles)
        assertNull(empty.overlay)
        assertNull(empty.detail)
        assertNull(empty.readerChrome)
    }

    @Test
    fun `ResolvedSlots names all eight regions`() {
        // The resolved contract is the total set of chrome regions; every one is required (non-null).
        val resolved = ResolvedSlots(
            headerSlot = header,
            homeHeader = homeHeader,
            dialog = dialog,
            settings = settings,
            tiles = tiles,
            overlay = overlay,
            detail = detail,
            readerChrome = readerChrome,
        )
        assertSame(header, resolved.headerSlot)
        assertSame(readerChrome, resolved.readerChrome)
    }

    @Test
    fun `ReaderScaffoldState required set is stable and optionals keep their defaults`() {
        // Only the required params named; the optional capabilities must keep their documented
        // defaults. Adding a *required* param breaks this construction (append with a default instead).
        val state = ReaderScaffoldState(
            chromeVisible = true,
            onToggleChrome = {},
            title = "t",
            onBack = {},
            onHome = {},
            onSettings = {},
            onPrev = {},
            onNext = {},
            content = {},
        )
        assertEquals(Color.Black, state.background)
        assertNull(state.tapZones)
        assertNull(state.footer)
        assertNull(state.persistentBars)
        assertTrue(state.showTapZoneHints)
        assertNull(state.bottomSheet)
        assertFalse(state.gestureExclusion)
    }

    @Test
    fun `AppShellState required set is stable and banner defaults to null`() {
        val state = AppShellState(
            destinations = emptyList(),
            selectedId = ShellDestinationId.LIBRARY,
            onSelect = {},
        )
        assertNull(state.banner)
    }
}
