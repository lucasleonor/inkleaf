package com.inkleaf.domain.repository

import com.inkleaf.domain.model.ColorProfile
import kotlinx.coroutines.flow.Flow

/** Management of the E-Ink color filter profiles. Source-/device-neutral. */
interface ColorProfileRepository {
    /** All profiles (built-ins first), reactive. */
    fun observeAll(): Flow<List<ColorProfile>>

    /** The active profile; falls back to [ColorProfile.OFF], never empty. */
    fun observeActive(): Flow<ColorProfile>

    /** Creates or updates; returns the id. Built-ins must not be updated. */
    suspend fun upsert(profile: ColorProfile): Long

    /** Deletes a custom profile. Built-ins are ignored. */
    suspend fun delete(id: Long)

    /**
     * Deletes ALL profiles originating from [pkg] (an uninstalled preset plugin).
     * Built-ins/custom profiles (pluginPackage = null) remain untouched. If the active pointer
     * points into the void afterwards, [observeActive] automatically falls back to [ColorProfile.OFF].
     */
    suspend fun deleteByPluginPackage(pkg: String)

    /** Marks the profile [id] as active. */
    suspend fun setActive(id: Long)
}
