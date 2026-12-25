package com.inkleaf.app.ui.shell

import com.inkleaf.domain.model.DisplayMode
import com.inkleaf.ui.shell.ShellDescriptor
import com.inkleaf.ui.shell.ShellNavStyle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AuroraShellTest {
    @Test fun `smartphone mode enforces floating nav`() =
        assertEquals(ShellDescriptor(ShellNavStyle.FLOATING_NAV), auroraShellOverride(DisplayMode.SMARTPHONE))

    @Test fun `eink mode no override`() =
        assertNull(auroraShellOverride(DisplayMode.EINK))
}
