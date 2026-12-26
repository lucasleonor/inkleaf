package com.inkleaf.app.ui.library

import com.inkleaf.app.ui.library.eink.EinkPagedGridRenderer
import com.inkleaf.app.ui.library.smartphone.SmartphoneScrollGridRenderer
import kotlin.test.Test
import kotlin.test.assertSame

/**
 * Unit tests for the renderer selector (restructure step 3 of the library grid plan): on
 * E-Ink devices the library grid is rendered paged ([EinkPagedGridRenderer]), everywhere
 * else as a scrolling grid ([SmartphoneScrollGridRenderer]). Both are singleton objects.
 */
class LibraryGridRendererTest {

    @Test
    fun `eink flag selects paged E-Ink renderer`() {
        assertSame(EinkPagedGridRenderer, libraryGridRenderer(eink = true))
    }

    @Test
    fun `smartphone flag selects scroll grid renderer`() {
        assertSame(SmartphoneScrollGridRenderer, libraryGridRenderer(eink = false))
    }
}
