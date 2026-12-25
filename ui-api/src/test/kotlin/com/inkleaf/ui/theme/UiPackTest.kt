package com.inkleaf.ui.theme

import androidx.compose.ui.graphics.Color
import com.inkleaf.domain.model.DisplayBehavior
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * `packFor` is the pure selection device class → [UiPack] along two orthogonal axes. Tested
 * that each of the three real classes gets its own built-in pack and the nonsensical combo
 * `(motion, !accent)` safely falls back to mono — the only invariant without another net.
 */
class UiPackTest {

    private val mono = DisplayBehavior(allowsMotion = false, allowsAccentColor = false)
    private val kaleido = DisplayBehavior(allowsMotion = false, allowsAccentColor = true)
    private val lcd = DisplayBehavior(allowsMotion = true, allowsAccentColor = true)

    @Test
    fun `each device class gets its own pack`() {
        assertSame(MonoEinkPack, packFor(mono))
        assertSame(KaleidoPack, packFor(kaleido))
        assertSame(AuroraPack, packFor(lcd))
    }

    @Test
    fun `nonsensical combo (motion, no accent) safely falls back to mono`() {
        val nonsensical = DisplayBehavior(allowsMotion = true, allowsAccentColor = false)
        assertSame(MonoEinkPack, packFor(nonsensical))
    }

    @Test
    fun `packs carry the designToken mapping of their class`() {
        // Mono/Kaleido/Lcd delegate their tokens to designTokensFor of their own class (tested directly).
        // The LCD class is served by AuroraPack at runtime (its own Cobalt tokens) — see packFor test;
        // LcdPack is still checked here as a standalone pack with a consistent mapping.
        assertEquals(designTokensFor(mono, dark = false), MonoEinkPack.designTokens(false))
        assertEquals(designTokensFor(kaleido, dark = false), KaleidoPack.designTokens(false))
        assertEquals(designTokensFor(lcd, dark = true), LcdPack.designTokens(true))
    }

    @Test
    fun `registry resolves packs by id and does not know unknown ones`() {
        assertSame(MonoEinkPack, UiPackRegistry.byId("mono-eink"))
        assertSame(KaleidoPack, UiPackRegistry.byId("kaleido"))
        assertSame(AuroraPack, UiPackRegistry.byId("aurora"))
        assertSame(LcdPack, UiPackRegistry.byId("lcd"))
        assertEquals(null, UiPackRegistry.byId("does-not-exist"))
    }

    @Test
    fun `registry forBehavior returns the same pack as packFor`() {
        // The registry is the hook point, but today does not change the device-class selection.
        assertSame(packFor(mono), UiPackRegistry.forBehavior(mono))
        assertSame(packFor(kaleido), UiPackRegistry.forBehavior(kaleido))
        assertSame(packFor(lcd), UiPackRegistry.forBehavior(lcd))
    }

    @Test
    fun `registry all lists exactly the four built-in packs`() {
        assertEquals(listOf("mono-eink", "kaleido", "aurora", "lcd"), UiPackRegistry.all().map { it.id })
    }

    @Test
    fun `colorScheme primary separates the three classes (mono B-W, kaleido muted, lcd full)`() {
        assertEquals(Color.Black, MonoEinkPack.colorScheme(dark = false).primary)
        assertEquals(Color.White, MonoEinkPack.colorScheme(dark = true).primary)
        assertEquals(AccentMuted, KaleidoPack.colorScheme(dark = false).primary)
        assertEquals(AccentVividLight, LcdPack.colorScheme(dark = false).primary)
        assertEquals(AccentVividDark, LcdPack.colorScheme(dark = true).primary)
    }

    @Test
    fun `look carriers separate e-ink from lcd (shapes flat-crisp vs soft, typography heavy vs light)`() {
        // Both e-ink packs share crisp corners; LCD is softer.
        assertSame(MonoEinkPack.shapes, KaleidoPack.shapes)
        assertNotSame(MonoEinkPack.shapes, LcdPack.shapes)
        // E-Ink raises font weights (readability without sub-pixels); LCD stays lighter.
        assertNotEquals(
            MonoEinkPack.typography.bodyMedium.fontWeight,
            LcdPack.typography.bodyMedium.fontWeight,
        )
    }
}
