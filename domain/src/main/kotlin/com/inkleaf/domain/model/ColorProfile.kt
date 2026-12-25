package com.inkleaf.domain.model

/**
 * A named E-Ink color filter profile. Source/device-neutral: numbers only.
 * Linear fields (saturation/contrast/brightness) become the GPU color matrix
 * (see [com.inkleaf.domain.color.buildColorMatrix]) — on covers AND reader pages.
 * Phase-2 fields (levels/gamma/unsharp/dither) only run through the
 * pixel kernel while reading (see [com.inkleaf.domain.color.applyPixelPipeline]).
 *
 * @param saturation 1.0 = neutral, 0.0 = grayscale, >1 = more vivid.
 * @param contrast   1.0 = neutral; scales around the midpoint.
 * @param brightness 0.0 = neutral; linear offset.
 * @param blackPoint 0.0 = neutral; tone-input black point (0.0..0.4).
 * @param whitePoint 1.0 = neutral; tone-input white point (0.6..1.0).
 * @param gamma      1.0 = neutral; >1 lifts midtones.
 * @param sharpenAmount 0.0 = neutral; strength of the unsharp mask.
 * @param sharpenRadius  box blur radius in px (1..3).
 * @param ditherMode  NONE = off.
 * @param ditherLevels steps per channel (2..64), only effective when ditherMode != NONE.
 * @param builtIn    built-in → not editable/deletable.
 * @param pluginPackage package name of the preset plugin that supplied this profile (null = built-in
 *   or user-created). Tagged profiles are treated as locked and are removed automatically when the
 *   plugin is uninstalled. Source/device-neutral: just a package tag, no source knowledge.
 */
data class ColorProfile(
    val id: Long,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    val blackPoint: Float = 0f,
    val whitePoint: Float = 1f,
    val gamma: Float = 1f,
    val sharpenAmount: Float = 0f,
    val sharpenRadius: Int = 1,
    val ditherMode: DitherMode = DitherMode.NONE,
    val ditherLevels: Int = 16,
    val builtIn: Boolean,
    val pluginPackage: String? = null,
) {
    /** True when the linear values change nothing (GPU matrix path, cover). */
    val isLinearNeutral: Boolean get() = saturation == 1f && contrast == 1f && brightness == 0f

    /** True when at least one phase-2 operation is set (reader pixel kernel needed). */
    val needsPixelPipeline: Boolean get() =
        blackPoint > 0f || whitePoint < 1f || gamma != 1f ||
            sharpenAmount > 0f || ditherMode != DitherMode.NONE

    /** True when the profile changes nothing at all (no filter needed). */
    val isNeutral: Boolean get() = isLinearNeutral && !needsPixelPipeline

    companion object {
        /** Fallback when no active profile exists: no filter. */
        val OFF = ColorProfile(id = 1L, name = "Off", saturation = 1f, contrast = 1f, brightness = 0f, builtIn = true)

        // Value ranges — SSOT for importers and ViewModel clamps.
        const val SATURATION_MIN = 0.5f
        const val SATURATION_MAX = 2.0f
        const val CONTRAST_MIN = 0.5f
        const val CONTRAST_MAX = 2.0f
        const val BRIGHTNESS_MIN = -0.5f
        const val BRIGHTNESS_MAX = 0.5f
    }
}
