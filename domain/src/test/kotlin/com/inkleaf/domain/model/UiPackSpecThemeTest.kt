package com.inkleaf.domain.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiPackSpecThemeTest {
    private fun spec(theme: ThemeSpec? = null) =
        UiPackSpec(packageName = "p", displayName = "d", abiVersion = 2, theme = theme)

    @Test fun `theme with colors counts as override`() =
        assertTrue(spec(ThemeSpec(dark = ColorRolesSpec(background = "#15171C"))).hasAnyOverride)

    @Test fun `empty spec is no override`() = assertFalse(spec().hasAnyOverride)

    @Test fun `ThemeSpec hasColors only for light or dark`() {
        assertTrue(ThemeSpec(light = ColorRolesSpec(accent = "#3D5AFE")).hasColors)
        assertFalse(ThemeSpec(cornerRadiusDp = 16).hasColors)
    }
}
