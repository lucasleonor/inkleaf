package com.inkleaf.ui.shell

import com.inkleaf.domain.model.ShellLayoutMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Pure form-factor resolution of the shell seam (contract in the `:ui-api` module): [formFactorFor] (from the
 * width) and [resolveFormFactor] (with user override via [ShellLayoutMode]). Compose-free,
 * unit-testable. The descriptor resolution (`descriptorFor`) is tested separately (`ShellDescriptorTest`);
 * the selection of the concrete host-owned `DeclarativeShell` via `ShellPackRegistry` is tested app-side
 * — it couples to app components and therefore lives in `:app`.
 */
class ShellFormFactorTest {

    @Test
    fun `narrow width is compact`() {
        assertEquals(ShellFormFactor.COMPACT, formFactorFor(widthDp = 411))
    }

    @Test
    fun `600dp and more is expanded`() {
        assertEquals(ShellFormFactor.EXPANDED, formFactorFor(widthDp = 600))
        assertEquals(ShellFormFactor.EXPANDED, formFactorFor(widthDp = 1264))
    }

    @Test
    fun `AUTO derives compact for a narrow width`() {
        assertEquals(ShellFormFactor.COMPACT, resolveFormFactor(ShellLayoutMode.AUTO, widthDp = 411))
    }

    @Test
    fun `AUTO derives expanded for a wide width`() {
        assertEquals(ShellFormFactor.EXPANDED, resolveFormFactor(ShellLayoutMode.AUTO, widthDp = 1264))
    }

    @Test
    fun `COMPACT override enforces compact even on a wide screen`() {
        assertEquals(ShellFormFactor.COMPACT, resolveFormFactor(ShellLayoutMode.COMPACT, widthDp = 1264))
    }

    @Test
    fun `EXPANDED override enforces expanded even on a narrow screen`() {
        assertEquals(ShellFormFactor.EXPANDED, resolveFormFactor(ShellLayoutMode.EXPANDED, widthDp = 320))
    }
}
