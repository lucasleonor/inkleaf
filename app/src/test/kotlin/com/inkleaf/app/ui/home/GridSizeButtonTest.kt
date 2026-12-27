package com.inkleaf.app.ui.home

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Unit tests for the zoom slider conversions in [GridSizeButton]: the slider is discrete
 * (positions 0..15 -> 0.5x..2.0x in 0.1x steps) and the persisted value must round-trip and snap.
 */
class GridSizeButtonTest {

    @Test
    fun `slider position maps to zoom endpoints and default`() {
        assertEquals(0.5f, sliderPositionToZoom(0), 1e-6f)
        assertEquals(1.0f, sliderPositionToZoom(5), 1e-6f)
        assertEquals(2.0f, sliderPositionToZoom(15), 1e-6f)
    }

    @Test
    fun `zoom maps to slider positions, clamped to range`() {
        assertEquals(0, zoomToSliderPosition(0.5f))
        assertEquals(5, zoomToSliderPosition(1.0f))
        assertEquals(15, zoomToSliderPosition(2.0f))
        assertEquals(0, zoomToSliderPosition(0.1f), "below range clamps to first position")
        assertEquals(15, zoomToSliderPosition(3.0f), "above range clamps to last position")
    }

    @Test
    fun `zoom round-trips through the slider position`() {
        for (pos in 0..15) {
            assertEquals(pos, zoomToSliderPosition(sliderPositionToZoom(pos)))
        }
    }

    @Test
    fun `arbitrary slider values snap to the nearest 0_1x step`() {
        assertEquals(0.6f, sliderValueToZoom(0.57f), 1e-6f)
        assertEquals(1.0f, sliderValueToZoom(0.96f), 1e-6f)
        assertEquals(0.5f, sliderValueToZoom(0.52f), 1e-6f)
        assertEquals(2.0f, sliderValueToZoom(1.99f), 1e-6f)
    }
}
