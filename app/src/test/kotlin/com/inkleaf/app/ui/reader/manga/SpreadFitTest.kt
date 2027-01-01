package com.inkleaf.app.ui.reader.manga

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpreadFitTest {

    @Test
    fun `landscape pair is height-driven and both pages fit the width`() {
        // landscape screen 2000x1000 → per-page share 1000x1000, portrait page aspect 0.7
        val (w, h) = fitPageSize(availW = 1000f, availH = 1000f, aspect = 0.7f)
        assertEquals(700f, w, 0.01f)
        assertEquals(1000f, h, 0.01f)
        assertTrue(2 * w <= 2000f) // the pair fits the screen width
    }

    @Test
    fun `portrait pair is width-driven and both pages fit the width`() {
        // portrait screen 1000x1500 → per-page share 500x1500, page aspect 0.7
        val (w, h) = fitPageSize(availW = 500f, availH = 1500f, aspect = 0.7f)
        assertEquals(500f, w, 0.01f) // capped by the width share, not the height
        assertEquals(500f / 0.7f, h, 0.01f)
        assertTrue(2 * w <= 1000f) // the pair fits the portrait screen width
    }

    @Test
    fun `wide page in a pair shrinks to its width share`() {
        val (w, h) = fitPageSize(availW = 500f, availH = 1500f, aspect = 2f)
        assertEquals(500f, w, 0.01f)
        assertEquals(250f, h, 0.01f)
    }
}
