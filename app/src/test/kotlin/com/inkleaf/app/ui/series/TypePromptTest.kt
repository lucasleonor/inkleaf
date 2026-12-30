package com.inkleaf.app.ui.series

import com.inkleaf.app.i18n.StringsDe
import com.inkleaf.app.i18n.StringsEn
import com.inkleaf.app.ui.series.TypePromptKind.INVALID
import com.inkleaf.app.ui.series.TypePromptKind.UNKNOWN
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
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

    @Test
    fun `invalid dialog body carries the format placeholder in both locales`() {
        assertTrue(StringsDe.invalidTypeDialogBody.contains("{format}"))
        assertTrue(StringsEn.invalidTypeDialogBody.contains("{format}"))
    }

    @Test
    fun `invalid dialog body substitutes the real format instead of the hardcoded list`() {
        val body = StringsEn.invalidTypeDialogBody.replace("{format}", "CBR")
        assertTrue(body.contains("(CBR)"))
        assertFalse(body.contains("CBZ/CBR/PDF"))
    }
}
