package com.inkleaf.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AuroraPackTest {
    @Test fun `id is aurora`() = assertEquals("aurora", AuroraPack.id)

    @Test fun `dark colorScheme carries Slate-Grey + Cobalt`() {
        val cs = AuroraPack.colorScheme(dark = true)
        assertEquals(Color(0xFF15171C), cs.background)
        assertEquals(Color(0xFF1C1F26), cs.surface)
        assertEquals(Cobalt, cs.primary)
    }

    @Test fun `light colorScheme carries white bg + neutral grey + Cobalt`() {
        // Aurora light refinement (c2f1ab4a): white bg + neutral grey (no blue tint).
        val cs = AuroraPack.colorScheme(dark = false)
        assertEquals(Color(0xFFFFFFFF), cs.background)
        assertEquals(Color(0xFFE1E1E4), cs.surfaceVariant)
        assertEquals(Cobalt, cs.primary)
    }

    @Test fun `designTokens = LCD-Klasse, Cobalt-Akzent, 16dp, Schatten`() {
        val t = AuroraPack.designTokens(dark = true)
        assertEquals(Cobalt, t.accent)
        assertEquals(16.dp, t.cornerRadius)
        assertTrue(t.usesShadows)
        // the dark flag does not change the Aurora tokens (LCD, static) — guard against naive wiring.
        assertEquals(Cobalt, AuroraPack.designTokens(dark = false).accent)
        assertTrue(AuroraPack.designTokens(dark = false).usesShadows)
    }

    @Test fun `shapes are soft 16dp medium`() =
        assertEquals(RoundedCornerShape(16.dp), AuroraPack.shapes.medium)
}
