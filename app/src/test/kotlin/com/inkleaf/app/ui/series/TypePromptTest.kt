package com.inkleaf.app.ui.series

import com.inkleaf.app.ui.series.TypePromptKind.INVALID
import com.inkleaf.app.ui.series.TypePromptKind.UNKNOWN
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TypePromptTest {

    @Test
    fun `epub never prompts even with unknown type`() {
        assertNull(typePromptFor("EPUB", null))
    }

    @Test
    fun `image file with unknown type prompts UNKNOWN`() {
        assertEquals(UNKNOWN, typePromptFor("CBZ", null))
        assertEquals(UNKNOWN, typePromptFor("CBR", null))
        assertEquals(UNKNOWN, typePromptFor("PDF", null))
    }

    @Test
    fun `image file marked NOVEL prompts INVALID`() {
        assertEquals(INVALID, typePromptFor("CBZ", "NOVEL"))
        assertEquals(INVALID, typePromptFor("PDF", "NOVEL"))
    }

    @Test
    fun `image file with known type does not prompt`() {
        assertNull(typePromptFor("CBZ", "MANGA"))
        assertNull(typePromptFor("PDF", "WEBTOON"))
        assertNull(typePromptFor("CBR", "COMIC"))
    }

    @Test
    fun `epub with known type does not prompt`() {
        assertNull(typePromptFor("EPUB", "NOVEL"))
    }
}
