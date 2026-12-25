package com.inkleaf.ui.shell

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Pure descriptor resolution of the shell seam: [descriptorFor] maps the form factor to the
 * nav arrangement vocabulary ([ShellNavStyle]). Compose-free, unit-testable — the built-in selection
 * as data, which the host's own `DeclarativeShell` (app) interprets. Carries the 1→3 path: the same
 * descriptor comes from external later (L2).
 */
class ShellDescriptorTest {

    @Test
    fun `EXPANDED selects the bottom-bar skeleton`() {
        assertEquals(ShellNavStyle.BOTTOM_BAR, descriptorFor(ShellFormFactor.EXPANDED).navStyle)
    }

    @Test
    fun `COMPACT selects the drawer skeleton`() {
        assertEquals(ShellNavStyle.DRAWER, descriptorFor(ShellFormFactor.COMPACT).navStyle)
    }
}
