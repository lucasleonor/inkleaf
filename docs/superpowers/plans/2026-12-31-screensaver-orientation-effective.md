# Plan: screensaver orientation on landscape devices (issue #58) — RESOLVED by removing the setting

**Goal (original):** The screensaver orientation setting (AUTO/PORTRAIT/LANDSCAPE/DEVICE) in Settings
should visibly work on a landscape device — PORTRAIT = cover shown portrait, centered, uncropped.

**Outcome (2026-12-31, device-verified):** Not achievable from the app. The in-app orientation
setting was **removed**; the standby image is always published at the exact device resolution and
the fill/crop toggle remains the only fit control.

## Root cause (verified against onyxsdk-device-1.3.5 + the com.onyx system APK on the device)

1. Set time: `ScreenSaverUtils.setScreenResource` (Android P+) only broadcasts `onyx.action.SCREENSAVER`;
   the system `ScreensaverReceiver` plain-copies the file to `/system/media/standby-N.png`. The app's
   bitmap is stored verbatim.
2. Display time: `OnyxDaydreamService` loads the saved image via `LoadAndScaleBitmapFromFileRequest`
   and scales it to the **current** screen size with the dream's scale type
   (`DreamUtils.getImageScaleType`, default CENTER_CROP) plus the dream's own rotation setting
   (`DreamSettingBean.needRotation/rotation`) — both are Onyx system settings, not app-controllable.
3. Therefore a device rotation *after* the image was set re-fits (and with CENTER_CROP, crops) the
   standby — exactly the "rotates and crops" seen even with the old always-portrait version.
   Confirmed live on the Boox: daydream captured in landscape letterboxing the portrait factory
   standby (white side bars), i.e. display-time fit is the daydream's.

An intermediate fix (commit ad185664) reinterpreted the setting as a fit frame inside an
always device-sized canvas. That is correct as far as the app controls (set-time orientation), but
cannot survive a post-set rotation, so the setting was removed as not useful in practice.

## Final state

- `ScreenSaverOrientation` enum, the `SettingsRepository` flow/setter, the Room key, the
  `SettingsViewModel` state/setter, the `SettingsContent` segmented row, and the i18n strings are gone.
- `ScreenSaverManager.fitToScreen` always uses the exact display size as canvas and fits the image
  per the fill/crop setting (`fitCentered`); `resolveTargetRect`/`resolveFitRect` removed.
- Tests: `ScreenSaverManagerTest` covers `fitCentered` only; all `SettingsRepository` stubs updated.
- `docs/DEVICE-VERIFICATION.md` records the daydream-owned display-time fit as the known limitation.

## Verification

- Unit: `./gradlew :app:testDebugUnitTest` — green (264 tests) with Java 21.
- Device: see DEVICE-VERIFICATION.md row "Screensaver standby on a rotated device".
