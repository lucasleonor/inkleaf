package com.inkleaf.ui.slots

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Pure geometry tests of the declarative tap-zone dispatch (`HorizontalThirds.dispatch`) — without
 * Compose. The thirds boundaries live at exactly one place (ui-api), no longer inline per reader.
 */
class ReaderTapZonesTest {

    private class Recorder {
        var fired: String? = null
        fun zones() = ReaderTapZones.HorizontalThirds(
            left = { fired = "left" },
            center = { fired = "center" },
            right = { fired = "right" },
        )
    }

    @Test
    fun `left portion triggers the left zone`() {
        val r = Recorder()
        r.zones().dispatch(xFraction = 0.1f)
        assertEquals("left", r.fired)
    }

    @Test
    fun `middle portion triggers the middle zone`() {
        val r = Recorder()
        r.zones().dispatch(xFraction = 0.5f)
        assertEquals("center", r.fired)
    }

    @Test
    fun `right portion triggers the right zone`() {
        val r = Recorder()
        r.zones().dispatch(xFraction = 0.9f)
        assertEquals("right", r.fired)
    }

    @Test
    fun `just under one third is still left`() {
        val r = Recorder()
        r.zones().dispatch(xFraction = 1f / 3f - 0.001f)
        assertEquals("left", r.fired)
    }

    @Test
    fun `just over two thirds is already right`() {
        val r = Recorder()
        r.zones().dispatch(xFraction = 2f / 3f + 0.001f)
        assertEquals("right", r.fired)
    }

    @Test
    fun `the thirds boundaries themselves fall to the center`() {
        val lower = Recorder()
        lower.zones().dispatch(xFraction = 1f / 3f)
        assertEquals("center", lower.fired)

        val upper = Recorder()
        upper.zones().dispatch(xFraction = 2f / 3f)
        assertEquals("center", upper.fired)
    }
}
