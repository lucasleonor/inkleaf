package com.komgareader.app.ui.reader

import com.komgareader.ui.slots.dispatch
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests for [pagedTapZones]: in RTL the pager is reversed (slot 0 on the right), so the LEFT
 * tap zone must fire "next" — otherwise tap navigation runs backwards for RTL manga.
 */
class PagedReaderTapZonesTest {

    private class Recorder {
        var fired: String? = null
        val prev = { fired = "prev" }
        val center = { fired = "center" }
        val next = { fired = "next" }
    }

    @Test
    fun `LTR - left zone fires prev, right zone fires next`() {
        val r = Recorder()
        val zones = pagedTapZones(isRtl = false, prev = r.prev, center = r.center, next = r.next)
        zones.dispatch(xFraction = 0.1f)
        assertEquals("prev", r.fired)
        zones.dispatch(xFraction = 0.9f)
        assertEquals("next", r.fired)
    }

    @Test
    fun `RTL - left zone fires next, right zone fires prev (pager is reversed)`() {
        val r = Recorder()
        val zones = pagedTapZones(isRtl = true, prev = r.prev, center = r.center, next = r.next)
        zones.dispatch(xFraction = 0.1f)
        assertEquals("next", r.fired)
        zones.dispatch(xFraction = 0.9f)
        assertEquals("prev", r.fired)
    }

    @Test
    fun `center zone fires center in both directions`() {
        val r = Recorder()
        pagedTapZones(isRtl = false, prev = r.prev, center = r.center, next = r.next).dispatch(xFraction = 0.5f)
        assertEquals("center", r.fired)
        pagedTapZones(isRtl = true, prev = r.prev, center = r.center, next = r.next).dispatch(xFraction = 0.5f)
        assertEquals("center", r.fired)
    }
}
