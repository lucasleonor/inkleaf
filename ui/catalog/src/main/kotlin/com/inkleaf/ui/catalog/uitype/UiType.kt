package com.inkleaf.ui.catalog.uitype

import com.inkleaf.domain.model.DisplayMode

/**
 * App-wide UI form-factor, driving which generic element implementation to use (E-Ink vs smartphone).
 * Set once at the root composition via [LocalUiType].
 */
enum class UiType {
    EINK,
    SMARTPHONE;

    /**
     * Maps a [DisplayMode] to the corresponding [UiType].
     * EINK → [EINK], SMARTPHONE → [SMARTPHONE].
     */
    companion object {
        fun fromDisplayMode(mode: DisplayMode): UiType = when (mode) {
            DisplayMode.EINK -> EINK
            DisplayMode.SMARTPHONE -> SMARTPHONE
        }
    }
}
