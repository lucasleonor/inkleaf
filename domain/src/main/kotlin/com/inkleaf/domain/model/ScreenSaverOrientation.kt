package com.inkleaf.domain.model

/**
 * Orientation of the frame the screensaver/standby image is fitted into (E-Ink devices only — see
 * [com.inkleaf.domain.eink.EinkController.setScreenSaverImage]). The published bitmap is ALWAYS the
 * exact device resolution — the Onyx standby silently rejects any other size — so this setting
 * picks a frame inside that canvas rather than resizing it. Independent of fill/crop: the image
 * is letterboxed or cropped within the chosen frame.
 *
 * - [AUTO] (default, first option): per image — tall images (h > w) get a portrait frame,
 *   wide images a landscape one, square images the whole canvas.
 * - [PORTRAIT]: always the largest centered portrait frame — on a landscape device the cover is
 *   letterboxed portrait, centered, no crop (issue #58).
 * - [LANDSCAPE]: always the largest centered landscape frame.
 * - [DEVICE] (last option): the whole device-sized canvas, i.e. follow the device's current
 *   orientation (landscape stays landscape).
 */
enum class ScreenSaverOrientation { AUTO, PORTRAIT, LANDSCAPE, DEVICE;

    companion object {
        /** Single source of truth for the default option (Room fallback, ViewModel initial value, UI fallback). */
        val DEFAULT: ScreenSaverOrientation = AUTO
    }
}
