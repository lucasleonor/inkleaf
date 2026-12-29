package com.inkleaf.ui.catalog.uitype

import com.inkleaf.domain.model.DisplayMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class UiTypeTest {

    @Test
    fun `fromDisplayMode maps EINK to EINK UiType`() {
        val result = UiType.fromDisplayMode(DisplayMode.EINK)
        assertEquals(UiType.EINK, result)
    }

    @Test
    fun `fromDisplayMode maps SMARTPHONE to SMARTPHONE UiType`() {
        val result = UiType.fromDisplayMode(DisplayMode.SMARTPHONE)
        assertEquals(UiType.SMARTPHONE, result)
    }
}
