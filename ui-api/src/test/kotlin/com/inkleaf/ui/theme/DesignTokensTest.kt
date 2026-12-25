package com.inkleaf.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.inkleaf.domain.model.DisplayBehavior
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * `designTokensFor` is the pure mapping device class → skin tokens. The three classes differ
 * along two orthogonal axes: mono `(!motion,!accent)`, Kaleido `(!motion,accent)`,
 * LCD `(motion,accent)`. Tested is the **mapping** against the named constants — not
 * concrete hex values, so the brand accent identity (P0.2) stays freely tunable.
 */
class DesignTokensTest {

    private val mono = DisplayBehavior(allowsMotion = false, allowsAccentColor = false)
    private val kaleido = DisplayBehavior(allowsMotion = false, allowsAccentColor = true)
    private val lcd = DisplayBehavior(allowsMotion = true, allowsAccentColor = true)

    @Test
    fun `mono eink is black-white, flat, without elevation`() {
        val light = designTokensFor(mono, dark = false)
        assertEquals(Color.Black, light.accent)
        assertEquals(Color.White, light.onAccent)
        assertEquals(false, light.usesShadows)
        assertEquals(0.dp, light.cardElevation)
        assertEquals(Color.White, designTokensFor(mono, dark = true).accent)
        assertEquals(Color.Black, designTokensFor(mono, dark = true).onAccent)
    }

    @Test
    fun `kaleido carries a muted accent but stays flat (e-ink)`() {
        val k = designTokensFor(kaleido, dark = false)
        assertEquals(AccentMuted, k.accent)
        assertEquals(AccentMuted, designTokensFor(kaleido, dark = true).accent)
        assertEquals(false, k.usesShadows)
        assertEquals(0.dp, k.cardElevation)
        // Kaleido sets onAccent = Color.White for light AND dark — the muted accent
        // has sufficient contrast on both backgrounds; mono/LCD invert this value.
        assertEquals(Color.White, k.onAccent)
        assertEquals(Color.White, designTokensFor(kaleido, dark = true).onAccent)
    }

    @Test
    fun `lcd carries the full accent, may have shadows and softer corners`() {
        val light = designTokensFor(lcd, dark = false)
        assertEquals(AccentVividLight, light.accent)
        assertEquals(AccentVividDark, designTokensFor(lcd, dark = true).accent)
        assertEquals(true, light.usesShadows)
        assertTrue(light.cardElevation > 0.dp) { "LCD should have elevation" }
        assertTrue(light.cornerRadius > designTokensFor(mono, dark = false).cornerRadius) {
            "LCD corners should be softer than E-Ink"
        }
    }

    @Test
    fun `the accent axis is independent of the motion axis`() {
        // mono and kaleido share !motion but differ in accent → the axes are separate.
        val monoAccent = designTokensFor(mono, dark = false).accent
        val kaleidoAccent = designTokensFor(kaleido, dark = false).accent
        assertTrue(monoAccent != kaleidoAccent) { "accent axis must not be coupled to motion" }
    }

    @Test
    fun `nonsensical combo (motion, no accent) safely falls back to mono`() {
        // (motion, !accent) is not a real device class; DesignTokens documents the safe
        // fallback to the mono branch. Protects the invariant against reordering the when arms.
        val nonsensical = DisplayBehavior(allowsMotion = true, allowsAccentColor = false)
        assertEquals(designTokensFor(mono, dark = false), designTokensFor(nonsensical, dark = false))
        assertEquals(designTokensFor(mono, dark = true), designTokensFor(nonsensical, dark = true))
    }
}
