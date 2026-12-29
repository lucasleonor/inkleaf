package com.inkleaf.app.ui.series

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UnknownTypePromptTest {

    @Test
    fun `epub never prompts even with unknown type`() {
        assertFalse(needsUnknownTypePrompt("EPUB", null))
    }

    @Test
    fun `image file with unknown type prompts`() {
        assertTrue(needsUnknownTypePrompt("CBZ", null))
        assertTrue(needsUnknownTypePrompt("CBR", null))
        assertTrue(needsUnknownTypePrompt("PDF", null))
    }

    @Test
    fun `image file with known type does not prompt`() {
        assertFalse(needsUnknownTypePrompt("CBZ", "MANGA"))
        assertFalse(needsUnknownTypePrompt("PDF", "WEBTOON"))
    }

    @Test
    fun `epub with known type does not prompt`() {
        assertFalse(needsUnknownTypePrompt("EPUB", "NOVEL"))
    }
}
