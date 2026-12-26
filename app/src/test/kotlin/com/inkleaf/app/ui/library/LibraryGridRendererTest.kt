package com.inkleaf.app.ui.library

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Unit tests for the renderer selector (restructure step 3 of the library grid plan): on
 * E-Ink devices the library grid is rendered paged ([EinkPagedGridRenderer]), everywhere
 * else as a scrolling grid ([SmartphoneScrollGridRenderer]).
 */
class LibraryGridRendererTest {

    @Test
    fun `eink flag selects paged E-Ink renderer`() {
        assertTrue(libraryGridRenderer(eink = true) is EinkPagedGridRenderer)
    }

    @Test
    fun `smartphone flag selects scroll grid renderer`() {
        assertTrue(libraryGridRenderer(eink = false) is SmartphoneScrollGridRenderer)
    }
}
