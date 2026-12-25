package com.inkleaf.domain.model

/**
 * Orientation of the published screensaver/standby image canvas (E-Ink devices only — see
 * [com.inkleaf.domain.eink.EinkController.setScreenSaverImage]). Independent of fill/crop:
 * the image is letterboxed or cropped within whatever canvas orientation is chosen here.
 *
 * - [AUTO] (default, first option): per image — tall images (h > w) get a portrait canvas,
 *   wide images a landscape one, square images follow the device.
 * - [PORTRAIT]: always a portrait canvas (short edge = width, long edge = height).
 * - [LANDSCAPE]: always a landscape canvas (long edge = width, short edge = height).
 * - [DEVICE] (last option): follow the device's current orientation (landscape stays landscape).
 */
enum class ScreenSaverOrientation { AUTO, PORTRAIT, LANDSCAPE, DEVICE;

    companion object {
        /** Single source of truth for the default option (Room fallback, ViewModel initial value, UI fallback). */
        val DEFAULT: ScreenSaverOrientation = AUTO
    }
}
