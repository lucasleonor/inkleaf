package com.inkleaf.domain.model

import com.inkleaf.domain.eink.EinkCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Proves the **two orthogonal axes** of the device class (motion ⟂ accent color).
 * A single `isEink` boolean cannot distinguish mono E-Ink, color E-Ink (Kaleido) and LCD
 * distinguish — [displayBehaviorFor] derives both flags separately.
 */
class DisplayBehaviorTest {

    private val mono = EinkCapabilities(hasEink = true, canColor = false, canInvert = true)
    private val kaleido = EinkCapabilities(hasEink = true, canColor = true, canInvert = true)
    private val lcd = EinkCapabilities(hasEink = false, canColor = true, canInvert = true)

    @Test fun `mono e-ink - no motion, no accent color`() {
        assertEquals(
            DisplayBehavior(allowsMotion = false, allowsAccentColor = false),
            displayBehaviorFor(DisplayMode.EINK, mono),
        )
    }

    @Test fun `e-ink mode is monochrome - no accent even on Kaleido (user decision)`() {
        // E-Ink mode = black/white accent, independent of the hardware's color capability.
        // Accent color only in smartphone mode. (Cover color is controlled separately by the color filter.)
        assertEquals(
            DisplayBehavior(allowsMotion = false, allowsAccentColor = false),
            displayBehaviorFor(DisplayMode.EINK, kaleido),
        )
    }

    @Test fun `smartphone - motion and accent color, independent of the caps`() {
        assertEquals(
            DisplayBehavior(allowsMotion = true, allowsAccentColor = true),
            displayBehaviorFor(DisplayMode.SMARTPHONE, mono),
        )
        assertEquals(
            DisplayBehavior(allowsMotion = true, allowsAccentColor = true),
            displayBehaviorFor(DisplayMode.SMARTPHONE, lcd),
        )
    }
}
