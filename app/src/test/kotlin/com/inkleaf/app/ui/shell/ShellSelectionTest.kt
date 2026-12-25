package com.inkleaf.app.ui.shell

import com.inkleaf.ui.shell.ShellDescriptor
import com.inkleaf.ui.shell.ShellFormFactor
import com.inkleaf.ui.shell.ShellNavStyle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * App-side half of the shell selection: the [ShellPackRegistry] maps the form factor onto the ONE
 * host-owned [DeclarativeShell], descriptor-driven. The [DeclarativeShell] couples to
 * app components and therefore lives in `:app`; the pure form-factor/descriptor resolution
 * (`formFactorFor`/`resolveFormFactor`/`descriptorFor`) is tested in the `:ui-api` module
 * (`ShellFormFactorTest`/`ShellDescriptorTest`).
 */
class ShellSelectionTest {

    @Test
    fun `expanded yields a bottom-bar DeclarativeShell`() {
        val pack = ShellPackRegistry.forFormFactor(ShellFormFactor.EXPANDED) as DeclarativeShell
        assertEquals(ShellNavStyle.BOTTOM_BAR, pack.descriptor.navStyle)
    }

    @Test
    fun `compact yields a drawer DeclarativeShell`() {
        val pack = ShellPackRegistry.forFormFactor(ShellFormFactor.COMPACT) as DeclarativeShell
        assertEquals(ShellNavStyle.DRAWER, pack.descriptor.navStyle)
    }

    @Test
    fun `a UI pack override beats the form factor`() {
        // Even with a wide form factor (Boox/tablet), the navStyle delivered by the UI pack wins.
        val pack = ShellPackRegistry.forFormFactor(
            ShellFormFactor.EXPANDED,
            override = ShellDescriptor(ShellNavStyle.DRAWER),
        ) as DeclarativeShell
        assertEquals(ShellNavStyle.DRAWER, pack.descriptor.navStyle)
    }
}
