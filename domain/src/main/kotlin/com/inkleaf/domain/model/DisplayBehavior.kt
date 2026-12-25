package com.inkleaf.domain.model

import com.inkleaf.domain.eink.EinkCapabilities

/**
 * Device behavior on two **orthogonal** axes — which a single `isEink` flag does not
 * carry (see `big-picture-and-goals.md`, section "Device classes are not binary"):
 *
 * | Klasse              | allowsMotion | allowsAccentColor |
 * |---------------------|--------------|-------------------|
 * | mono E-Ink          | false        | false             |
 * | Farb-E-Ink (Kaleido)| false        | false             |
 * | LCD-Phone/-Tablet   | true         | true              |
 *
 * [allowsMotion] = false ⇒ no animations/transitions (E-Ink ghosting). [allowsAccentColor]
 * = false ⇒ monochrome/black-and-white accent. `LocalEinkMode` remains as a thin derived
 * bridge `!allowsMotion`, so existing consumers stay untouched.
 *
 * **User decision (verified on real Go Color 7 hardware):** the **E-Ink mode is monochrome** —
 * even on Kaleido the UI accent color is **black** (muted indigo looked wrong). Accent color
 * only exists in smartphone mode. The [allowsAccentColor] axis stays in the model (for a future
 * color E-Ink profile) but is no longer set by E-Ink mode. The **cover color** on Kaleido
 * is controlled independently by the color filters, not by this accent.
 */
data class DisplayBehavior(
    val allowsMotion: Boolean,
    val allowsAccentColor: Boolean,
) {
    companion object {
        /** Safest default before the first resolution: mono E-Ink (no motion, no accent). */
        val MONO_EINK = DisplayBehavior(allowsMotion = false, allowsAccentColor = false)
    }
}

/**
 * Derives the [DisplayBehavior] from the user display mode [mode]. Both axes follow the
 * deliberate user choice: **E-Ink mode = no motion, monochrome (black accent)** — even on
 * color-capable hardware; smartphone mode = motion + accent color. [capabilities] deliberately
 * **no longer** flows into the accent color (E-Ink should be black, not muted indigo).
 */
fun displayBehaviorFor(mode: DisplayMode, @Suppress("UNUSED_PARAMETER") capabilities: EinkCapabilities): DisplayBehavior =
    when (mode) {
        DisplayMode.SMARTPHONE -> DisplayBehavior(allowsMotion = true, allowsAccentColor = true)
        DisplayMode.EINK -> DisplayBehavior(allowsMotion = false, allowsAccentColor = false)
    }
