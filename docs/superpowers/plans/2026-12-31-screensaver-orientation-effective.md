# Plan: make the existing screensaver orientation/fill-crop settings actually work (issue #58)

**Goal:** The screensaver settings (canvas orientation + fill/crop) already exist in Settings and are
already persisted and already trigger `ScreenSaverManager.reapply()` — but on a landscape device
changing them visibly does nothing. Fix the existing logic so the settings take effect. **No new
setting.** In particular: on a landscape device, orientation = PORTRAIT must render the cover
portrait, centered, uncropped.

## Root cause

`ScreenSaverManager.fitToScreen` implements the orientation setting by **swapping the canvas
dimensions** (portrait canvas = `min(dmW,dmH) x max(dmW,dmH)`). But the Onyx standby only accepts an
image at the **exact device resolution** (see the comment in `applyCached`; verified on device: a
mismatched-size image is silently rejected, no standby update). So on a landscape device (e.g.
1680x1264), PORTRAIT — and AUTO with a tall cover — produce a 1264x1680 bitmap that the Onyx
standby silently drops. That is exactly the reported "changing the settings does nothing". The
fill/crop toggle only ever manifests as the top/bottom crop on the landscape canvas.

## Fix (existing settings only)

The published bitmap **always stays at exact device resolution** (`dm.widthPixels x dm.heightPixels`
as currently reported). `ScreenSaverOrientation` is reinterpreted as the **fit rectangle inside
that canvas**:

| Setting | Fit rect inside the device canvas |
|---|---|
| `DEVICE` | whole canvas (current behavior) |
| `PORTRAIT` | largest centered **portrait** rect; image fitted per fill/crop within that rect — contain (fill/crop off) = letterboxed, no crop, exactly what #58 asks |
| `LANDSCAPE` | largest centered landscape rect |
| `AUTO` (default) | per image aspect: tall image → portrait rect, wide → landscape rect, square → whole canvas |

fill/crop (cover) still applies, but within the chosen rect — so PORTRAIT + fill/crop fills the
portrait rect and crops inside it; no distortion, still portrait-shaped.

Pure helpers in `ScreenSaverManager.kt` change semantics from "canvas orientation" to "fit rect":
`resolvePortraitCanvas(...)` is replaced by something like
`resolveFitRect(orientation, srcW, srcH, dmW, dmH, cover): FitRect` (canvas is always dmW x dmH).
`fitCentered` is reused to fit the image into that rect.

## Steps

1. ~~Discard the previous session's uncommitted changes in the worktree~~ done (`git checkout -- .`;
   branch `issue-58-screensaver-portrait` kept, cut from main @ 2a6d422e).
2. ~~`ScreenSaverManager.kt`~~ done — `fitToScreen` keeps the canvas at exact device size and calls
   the new pure `resolveFitRect(orientation, srcW, srcH, dmW, dmH, cover)` = `resolveTargetRect`
   (orientation frame inside the canvas) + `fitCentered` (image into the frame, offset back).
   `resolvePortraitCanvas` removed. No changes to `SettingsRepository`, Room, `SettingsViewModel`,
   `SettingsContent`, or i18n: the wiring (`setScreenSaverOrientation` / `setScreenSaverFillCrop`
   → `reapply()`) already exists on main.
3. ~~`ScreenSaverManagerTest.kt`~~ done — orientation tests rewritten for `resolveTargetRect` /
   `resolveFitRect` incl. landscape-device cases; all expected rects verified against a reference
   implementation of the same math.
4. ~~`docs/DEVICE-VERIFICATION.md`~~ done — new open row for landscape-device standby verification.
   Also updated the `ScreenSaverOrientation` KDoc to the frame semantics (docs-match-code).

## Verification

- Unit: `./gradlew :app:testDebugUnitTest --tests '*ScreenSaverManagerTest*'` (no Java in the agent
  environment — must run on your machine).
- Device (Boox, landscape): Settings → screensaver orientation PORTRAIT, toggle fill/crop; standby
  shows the cover centered in portrait, no crop; logcat shows the publish + reload broadcasts.

## Open questions

- None blocking. AUTO keeps its current per-image meaning (tall → portrait rect), now actually
  visible on landscape devices.
