package com.inkleaf.data.plugin

import com.inkleaf.domain.model.ColorProfile
import com.inkleaf.plugin.ColorPresetSpec
import com.inkleaf.plugin.PluginAbi

/**
 * Converts a [ColorPresetSpec] (plugin type c, declarative data) into a [ColorProfile].
 * Lives in :data because it must know both :plugin-api (spec) and :domain (ColorProfile).
 *
 * ABI compatibility: [toProfileOrNull] returns null when the spec lies outside the
 * supported ABI range. [toProfile] assumes a compatible spec.
 */
object ColorPresetImporter {

    /**
     * Returns null when:
     * - [spec.abiVersion] is outside [PluginAbi.MIN_SUPPORTED]..[PluginAbi.VERSION],
     * - [spec.name] is empty or only whitespace,
     * - a numeric value is not finite (NaN or Infinity — [Float.coerceIn] leaves
     *   NaN unchanged, which would create corrupt entries in the DB).
     * Otherwise: clamped to the ColorProfile value ranges, builtIn = false.
     */
    fun toProfileOrNull(spec: ColorPresetSpec): ColorProfile? {
        if (spec.abiVersion < PluginAbi.MIN_SUPPORTED || spec.abiVersion > PluginAbi.VERSION) return null
        if (spec.name.isBlank()) return null
        if (!spec.saturation.isFinite() || !spec.contrast.isFinite() || !spec.brightness.isFinite()) return null
        return toProfile(spec)
    }

    /**
     * Creates a [ColorProfile] from [spec] with clamped values, builtIn = false, id = 0
     * (Room assigns the real id on upsert). Assumes compatible ABI, non-empty name and
     * finite values — use [toProfileOrNull] when these have not been checked yet.
     */
    fun toProfile(spec: ColorPresetSpec): ColorProfile = ColorProfile(
        id = 0L,
        name = spec.name,
        saturation = spec.saturation.coerceIn(ColorProfile.SATURATION_MIN, ColorProfile.SATURATION_MAX),
        contrast = spec.contrast.coerceIn(ColorProfile.CONTRAST_MIN, ColorProfile.CONTRAST_MAX),
        brightness = spec.brightness.coerceIn(ColorProfile.BRIGHTNESS_MIN, ColorProfile.BRIGHTNESS_MAX),
        builtIn = false,
    )
}
