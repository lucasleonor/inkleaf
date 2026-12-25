# Color filter phase 2 — pixel-pipeline implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Run reader pages (all 3 viewers) through a pixel-based filter pipeline (linear → Levels → Gamma → Unsharp mask → Dithering); library covers stay on the cheap GPU matrix.

**Architecture:** Pure pixel kernel `applyPixelPipeline` in `domain/color` (no Android import, in-place on ARGB `IntArray`). Integration in the `app` module via (a) a Coil `Transformation` for Coil pages (Paged/Webtoon) and (b) a bitmap wrapper for MuPDF pages (EPUB). A new CompositionLocal `LocalColorProfile` passes the active profile to the reader wrappers. `ColorProfile` gains neutral phase-2 fields; Room v7→v8 adds columns + a demo built-in. The cover path and browsing stay unchanged (linear GPU matrix only).

**Tech Stack:** Kotlin, Jetpack Compose, Coil 2.7.0 (`coil.transform.Transformation`), Room, Hilt, kotlin.test/JUnit4.

**Spec:** `docs/superpowers/specs/2026-06-07-eink-color-filter-phase2-design.md`

**Important project convention:** Bash commands as one-liners (no newlines). Real umlaut characters in all German texts. Tests run with `./gradlew :module:test` (JVM unit) or `:data:connectedDebugAndroidTest` (Room migration, emulator required). Follow the E-ink design language (`komga-eink-ui` skill) for UI work.

---

## File structure (responsibilities)

**New:**
- `domain/src/main/kotlin/com/komgareader/domain/model/DitherMode.kt` — Enum.
- `domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt` — `applyPixelPipeline` + `buildGammaLut` (pure Kotlin).
- `domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt` — Kernel-Tests.
- `app/src/main/kotlin/com/komgareader/app/color/ColorPipelineTransformation.kt` — Coil transformation, applies the kernel to the decoded bitmap.
- `app/src/main/kotlin/com/komgareader/app/ui/components/FilteredReaderImage.kt` — `FilteredReaderAsyncImage` + `FilteredReaderImage` + `LocalColorProfile`.

**Changed:**
- `domain/.../model/ColorProfile.kt` — new fields + `isLinearNeutral`/`needsPixelPipeline`.
- `app/.../ui/components/FilteredImage.kt` — switch `toColorFilterOrNull` to `isLinearNeutral`.
- `data/.../db/Entities.kt` — `ColorProfileEntity` new columns.
- `data/.../db/AppDatabase.kt` — v7→v8, `MIGRATION_7_8`, `seedColorProfiles` extended.
- `data/.../di/DataModule.kt` — register the migration.
- `data/.../repository/RoomColorProfileRepository.kt` — mapper new fields.
- `app/.../MainActivity.kt` — `LocalColorProfile` provide.
- `app/.../ui/reader/PagedReaderScreen.kt`, `WebtoonReaderScreen.kt`, `EpubReaderScreen.kt` — reader wrapper use.
- `app/.../ui/settings/ColorFilterViewModel.kt` — `EditState` + update/save functions.
- `app/.../ui/settings/ColorFilterSettingsContent.kt` — "Advanced" section + dither + preview on the full pipeline.
- `app/.../i18n/Strings.kt` — new keys (DE+EN).
- `data/src/androidTest/.../ColorProfileSeedTest.kt` — Seed-Erwartungen.

---

## Task 1: Domain — DitherMode-Enum

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/DitherMode.kt`

- [ ] **Step 1: Enum create**

```kotlin
package com.komgareader.domain.model

/** Dithering method for the reader pixel pipeline. NONE = off (neutral). */
enum class DitherMode { NONE, FLOYD_STEINBERG, ORDERED }
```

- [ ] **Step 2: Check build**

Run: `./gradlew :domain:compileKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/DitherMode.kt && git commit -m "feat(domain): DitherMode enum for phase-2 pipeline"
```

---

## Task 2: Domain — extend ColorProfile with phase-2 fields

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/model/ColorProfileTest.kt` (Create)

- [ ] **Step 1: write a failing test**

Create `domain/src/test/kotlin/com/komgareader/domain/model/ColorProfileTest.kt`:

```kotlin
package com.komgareader.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ColorProfileTest {

    private fun base() = ColorProfile(
        id = 9, name = "T", saturation = 1f, contrast = 1f, brightness = 0f, builtIn = false,
    )

    @Test
    fun `neutral profile is isNeutral and needs no pixel pipeline`() {
        val p = base()
        assertTrue(p.isLinearNeutral)
        assertFalse(p.needsPixelPipeline)
        assertTrue(p.isNeutral)
    }

    @Test
    fun `only linear values set needs no pixel pipeline`() {
        val p = base().copy(saturation = 1.4f)
        assertFalse(p.isLinearNeutral)
        assertFalse(p.needsPixelPipeline)
        assertFalse(p.isNeutral)
    }

    @Test
    fun `gamma not equal to 1 needs the pixel pipeline`() {
        assertTrue(base().copy(gamma = 1.2f).needsPixelPipeline)
    }

    @Test
    fun `levels unsharp and dither trigger the pixel pipeline`() {
        assertTrue(base().copy(blackPoint = 0.05f).needsPixelPipeline)
        assertTrue(base().copy(whitePoint = 0.9f).needsPixelPipeline)
        assertTrue(base().copy(sharpenAmount = 0.5f).needsPixelPipeline)
        assertTrue(base().copy(ditherMode = DitherMode.FLOYD_STEINBERG).needsPixelPipeline)
    }
}
```

- [ ] **Step 2: Run test, expect red**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.model.ColorProfileTest" -q`
Expected: FAIL — compile error (`gamma`, `blackPoint`, `needsPixelPipeline` etc. do not exist).

- [ ] **Step 3: ColorProfile extend**

Replace the complete content of `domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt`:

```kotlin
package com.komgareader.domain.model

/**
 * A named E-ink color-filter profile. Source/device-neutral: numbers only.
 * Linear fields (saturation/contrast/brightness) go into the GPU ColorMatrix
 * (see [com.komgareader.domain.color.buildColorMatrix]) — on covers AND reader pages.
 * Phase-2 fields (Levels/Gamma/Unsharp/Dither) only run through the
 * pixel kernel while reading (see [com.komgareader.domain.color.applyPixelPipeline]).
 *
 * @param saturation 1.0 = neutral, 0.0 = grayscale, >1 = more vivid.
 * @param contrast   1.0 = neutral; scales around the mean.
 * @param brightness 0.0 = neutral; linear offset.
 * @param blackPoint 0.0 = neutral; tone input black point (0.0..0.4).
 * @param whitePoint 1.0 = neutral; tone-value input white point (0.6..1.0).
 * @param gamma      1.0 = neutral; >1 lifts midtones.
 * @param sharpenAmount 0.0 = neutral; strength of the unsharp mask.
 * @param sharpenRadius  Box-Blur-Radius in px (1..3).
 * @param ditherMode  NONE = aus.
 * @param ditherLevels Levels per channel (2..64), only effective when ditherMode != NONE.
 * @param builtIn    shipped → not editable/deletable.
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
        /** Fallback when no profile is active: no filter. */
        val OFF = ColorProfile(id = 1L, name = "Aus", saturation = 1f, contrast = 1f, brightness = 0f, builtIn = true)
    }
}
```

- [ ] **Step 4: Run tests, expect green**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.model.ColorProfileTest" -q`
Expected: PASS (4 Tests).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt domain/src/test/kotlin/com/komgareader/domain/model/ColorProfileTest.kt && git commit -m "feat(domain): ColorProfile gains phase-2 fields + needsPixelPipeline"
```

---

## Task 3: Domain — buildGammaLut

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt` (Create)

- [ ] **Step 1: write a failing test**

Create `domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt`:

```kotlin
package com.komgareader.domain.color

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PixelPipelineTest {

    @Test
    fun `gamma 1 yields the identity LUT`() {
        val lut = buildGammaLut(1f)
        assertEquals(256, lut.size)
        for (i in 0..255) assertEquals(i, lut[i], "Index $i")
    }

    @Test
    fun `gamma LUT fixes the endpoints`() {
        val lut = buildGammaLut(2.2f)
        assertEquals(0, lut[0])
        assertEquals(255, lut[255])
    }

    @Test
    fun `gamma greater than 1 lifts the midtones`() {
        // out = 255 * (in/255)^(1/gamma); gamma>1 => 1/gamma<1 => midtone rises.
        val lut = buildGammaLut(2.2f)
        assertTrue(lut[128] > 128, "lut[128]=${lut[128]} should be > 128")
    }
}
```

- [ ] **Step 2: Run test, expect red**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.color.PixelPipelineTest" -q`
Expected: FAIL — `buildGammaLut` not found.

- [ ] **Step 3: buildGammaLut implement**

Create `domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt`:

```kotlin
package com.komgareader.domain.color

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 256-entry lookup for gamma correction: out = 255 * (in/255)^(1/gamma).
 * gamma == 1 → identity. gamma > 1 lifts midtones (Kaleido looks flat/dark).
 */
fun buildGammaLut(gamma: Float): IntArray {
    val lut = IntArray(256)
    if (gamma == 1f) {
        for (i in 0..255) lut[i] = i
        return lut
    }
    val invGamma = 1.0 / gamma
    for (i in 0..255) {
        lut[i] = (255.0 * (i / 255.0).pow(invGamma)).roundToInt().coerceIn(0, 255)
    }
    return lut
}
```

- [ ] **Step 4: Run tests, expect green**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.color.PixelPipelineTest" -q`
Expected: PASS (3 Tests).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt && git commit -m "feat(domain): buildGammaLut (256-entry-Gamma-LUT)"
```

---

## Task 4: Domain — applyPixelPipeline: Tonal-levels (linear + Levels + Gamma)

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt`
- Modify: `domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt`

Background: ARGB pixels are ints in the format `(A<<24)|(R<<16)|(G<<8)|B`. The kernel works in-place. Neutral stages are skipped.

- [ ] **Step 1: Add failing tests**

Append to `PixelPipelineTest.kt` (inside the class):

```kotlin
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF

    private fun profile(
        saturation: Float = 1f, contrast: Float = 1f, brightness: Float = 0f,
        blackPoint: Float = 0f, whitePoint: Float = 1f, gamma: Float = 1f,
        sharpenAmount: Float = 0f, sharpenRadius: Int = 1,
        ditherMode: com.komgareader.domain.model.DitherMode = com.komgareader.domain.model.DitherMode.NONE,
        ditherLevels: Int = 16,
    ) = com.komgareader.domain.model.ColorProfile(
        id = 1, name = "p", saturation = saturation, contrast = contrast, brightness = brightness,
        blackPoint = blackPoint, whitePoint = whitePoint, gamma = gamma,
        sharpenAmount = sharpenAmount, sharpenRadius = sharpenRadius,
        ditherMode = ditherMode, ditherLevels = ditherLevels, builtIn = false,
    )

    @Test
    fun `neutral profile leaves pixels unchanged`() {
        val px = intArrayOf(argb(10, 128, 240), argb(0, 0, 0), argb(255, 255, 255))
        val copy = px.copyOf()
        applyPixelPipeline(px, width = 3, height = 1, profile = profile())
        assertTrue(px.contentEquals(copy))
    }

    @Test
    fun `levels clip below the black point to 0 and above the white point to 255`() {
        // blackPoint 0.2 => 51, whitePoint 0.8 => 204. Values below/above clip.
        val px = intArrayOf(argb(40, 128, 230))
        applyPixelPipeline(px, 1, 1, profile(blackPoint = 0.2f, whitePoint = 0.8f))
        assertEquals(0, r(px[0]), "40 < 51 => 0")
        assertEquals(255, b(px[0]), "230 > 204 => 255")
        // Mittelwert 128 → (128-51)/(204-51)*255 ≈ 128
        assertTrue(g(px[0]) in 120..136, "g=${g(px[0])}")
    }

    @Test
    fun `linear part matches buildColorMatrix`() {
        val p = profile(saturation = 1.4f, contrast = 1.15f, brightness = 0.05f)
        val m = buildColorMatrix(1.4f, 1.15f, 0.05f)
        val rIn = 90; val gIn = 130; val bIn = 200
        val px = intArrayOf(argb(rIn, gIn, bIn))
        applyPixelPipeline(px, 1, 1, p)
        val expR = (m[0] * rIn + m[1] * gIn + m[2] * bIn + m[4]).toInt().coerceIn(0, 255)
        assertEquals(expR, r(px[0]), "R via Matrix")
    }

    @Test
    fun `gamma lifts a mid-gray pixel`() {
        val px = intArrayOf(argb(128, 128, 128))
        applyPixelPipeline(px, 1, 1, profile(gamma = 2.2f))
        assertTrue(r(px[0]) > 128 && g(px[0]) > 128 && b(px[0]) > 128)
    }
```

- [ ] **Step 2: Run test, expect red**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.color.PixelPipelineTest" -q`
Expected: FAIL — `applyPixelPipeline` not found.

- [ ] **Step 3: applyPixelPipeline (Tonal-levels) implement**

Add to `PixelPipeline.kt` (import at the top + functions):

```kotlin
import com.komgareader.domain.model.ColorProfile
```

```kotlin
/**
 * Processes ARGB pixels ([px], format (A<<24)|(R<<16)|(G<<8)|B) in-place with the full
 * filter pipeline: linear (sat→contrast→brightness) → Levels → Gamma → unsharp mask →
 * Dithering. Neutral stages are skipped. Pure Kotlin, without Android.
 */
fun applyPixelPipeline(px: IntArray, width: Int, height: Int, profile: ColorProfile) {
    if (!profile.isLinearNeutral) applyLinear(px, profile.saturation, profile.contrast, profile.brightness)
    if (profile.blackPoint > 0f || profile.whitePoint < 1f || profile.gamma != 1f) {
        applyToneLut(px, buildToneLut(profile.blackPoint, profile.whitePoint, profile.gamma))
    }
}

/** Levels (black/white point stretch) followed by gamma, as a combined 256-LUT. */
internal fun buildToneLut(blackPoint: Float, whitePoint: Float, gamma: Float): IntArray {
    val bp = (blackPoint * 255f)
    val wp = (whitePoint * 255f)
    val span = (wp - bp).coerceAtLeast(1f)
    val gammaLut = buildGammaLut(gamma)
    val lut = IntArray(256)
    for (i in 0..255) {
        val leveled = (((i - bp) / span) * 255f).roundToInt().coerceIn(0, 255)
        lut[i] = gammaLut[leveled]
    }
    return lut
}

private fun applyToneLut(px: IntArray, lut: IntArray) {
    for (idx in px.indices) {
        val p = px[idx]
        val a = p and -0x1000000 // 0xFF000000
        val r = lut[(p shr 16) and 0xFF]
        val g = lut[(p shr 8) and 0xFF]
        val b = lut[p and 0xFF]
        px[idx] = a or (r shl 16) or (g shl 8) or b
    }
}

/** Applies the linear ColorMatrix (see [buildColorMatrix]) per pixel, clamped to 0..255. */
private fun applyLinear(px: IntArray, saturation: Float, contrast: Float, brightness: Float) {
    val m = buildColorMatrix(saturation, contrast, brightness)
    for (idx in px.indices) {
        val p = px[idx]
        val a = p and -0x1000000
        val rIn = (p shr 16) and 0xFF
        val gIn = (p shr 8) and 0xFF
        val bIn = p and 0xFF
        val r = (m[0] * rIn + m[1] * gIn + m[2] * bIn + m[4]).roundToInt().coerceIn(0, 255)
        val g = (m[5] * rIn + m[6] * gIn + m[7] * bIn + m[9]).roundToInt().coerceIn(0, 255)
        val b = (m[10] * rIn + m[11] * gIn + m[12] * bIn + m[14]).roundToInt().coerceIn(0, 255)
        px[idx] = a or (r shl 16) or (g shl 8) or b
    }
}
```

Note: `buildColorMatrix` is in the same package (`com.komgareader.domain.color`) — no import needed.

- [ ] **Step 4: Run tests, expect green**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.color.PixelPipelineTest" -q`
Expected: PASS (all previous + 4 new).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt && git commit -m "feat(domain): pixel pipeline Tonal-levels (linear + Levels + Gamma)"
```

---

## Task 5: Domain — unsharp mask level

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt`
- Modify: `domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt`

- [ ] **Step 1: Add failing test**

Append to `PixelPipelineTest.kt`:

```kotlin
    @Test
    fun `unsharp mask increases the contrast at an edge`() {
        // 4x1 edge: dark | dark | light | light. After unsharp the dark pixel at the
        // edge gets darker and the light one lighter (local contrast increases).
        val px = intArrayOf(argb(100, 100, 100), argb(100, 100, 100), argb(160, 160, 160), argb(160, 160, 160))
        applyPixelPipeline(px, width = 4, height = 1, profile(sharpenAmount = 1.0f, sharpenRadius = 1))
        assertTrue(g(px[1]) < 100, "edge pixel dark side: ${g(px[1])} < 100")
        assertTrue(g(px[2]) > 160, "edge pixel light side: ${g(px[2])} > 160")
    }
```

- [ ] **Step 2: Run test, expect red**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.color.PixelPipelineTest" -q`
Expected: FAIL — edge pixels unchanged (unsharp not implemented yet).

- [ ] **Step 3: Add the unsharp stage**

In `applyPixelPipeline` after the tonal block, before the end of the function, insert:

```kotlin
    if (profile.sharpenAmount > 0f) applyUnsharp(px, width, height, profile.sharpenAmount, profile.sharpenRadius)
```

And the helper functions at the end of the file:

```kotlin
/**
 * unsharp mask: out = clamp(in + amount * (in - blur)). [radius] = Box-Blur-Radius in px.
 * Works per channel on a blurred copy of the input values (no in-place feedback).
 */
private fun applyUnsharp(px: IntArray, width: Int, height: Int, amount: Float, radius: Int) {
    val n = px.size
    val rIn = IntArray(n); val gIn = IntArray(n); val bIn = IntArray(n)
    for (i in 0 until n) {
        val p = px[i]
        rIn[i] = (p shr 16) and 0xFF; gIn[i] = (p shr 8) and 0xFF; bIn[i] = p and 0xFF
    }
    val rBlur = boxBlur(rIn, width, height, radius)
    val gBlur = boxBlur(gIn, width, height, radius)
    val bBlur = boxBlur(bIn, width, height, radius)
    for (i in 0 until n) {
        val a = px[i] and -0x1000000
        val r = (rIn[i] + amount * (rIn[i] - rBlur[i])).roundToInt().coerceIn(0, 255)
        val g = (gIn[i] + amount * (gIn[i] - gBlur[i])).roundToInt().coerceIn(0, 255)
        val b = (bIn[i] + amount * (bIn[i] - bBlur[i])).roundToInt().coerceIn(0, 255)
        px[i] = a or (r shl 16) or (g shl 8) or b
    }
}

/** Simple (separable) box blur over a channel array. */
private fun boxBlur(src: IntArray, width: Int, height: Int, radius: Int): IntArray {
    val tmp = IntArray(src.size)
    val out = IntArray(src.size)
    // horizontal
    for (y in 0 until height) {
        val row = y * width
        for (x in 0 until width) {
            var sum = 0; var cnt = 0
            for (dx in -radius..radius) {
                val xx = x + dx
                if (xx in 0 until width) { sum += src[row + xx]; cnt++ }
            }
            tmp[row + x] = sum / cnt
        }
    }
    // vertical
    for (y in 0 until height) {
        for (x in 0 until width) {
            var sum = 0; var cnt = 0
            for (dy in -radius..radius) {
                val yy = y + dy
                if (yy in 0 until height) { sum += tmp[yy * width + x]; cnt++ }
            }
            out[y * width + x] = sum / cnt
        }
    }
    return out
}
```

- [ ] **Step 4: Run tests, expect green**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.color.PixelPipelineTest" -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt && git commit -m "feat(domain): Unsharp-mask stage (box blur + sharpening)"
```

---

## Task 6: Domain — Dithering (Floyd-Steinberg + Ordered)

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt`
- Modify: `domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt`

- [ ] **Step 1: Add failing tests**

Append to `PixelPipelineTest.kt`:

```kotlin
    @Test
    fun `Floyd-Steinberg preserves the mean brightness of a gray field`() {
        val n = 16 * 16
        val px = IntArray(n) { argb(120, 120, 120) }
        applyPixelPipeline(px, 16, 16, profile(ditherMode = com.komgareader.domain.model.DitherMode.FLOYD_STEINBERG, ditherLevels = 4))
        val mean = px.map { g(it) }.average()
        // Error diffusion preserves the average (± a few levels of tolerance at the edge).
        assertTrue(mean in 100.0..140.0, "mean=$mean")
    }

    @Test
    fun `ordered is deterministic`() {
        val a = IntArray(8 * 8) { argb(90, 130, 200) }
        val b = a.copyOf()
        val p = profile(ditherMode = com.komgareader.domain.model.DitherMode.ORDERED, ditherLevels = 8)
        applyPixelPipeline(a, 8, 8, p)
        applyPixelPipeline(b, 8, 8, p)
        assertTrue(a.contentEquals(b))
    }

    @Test
    fun `dither at 256 levels is nearly lossless`() {
        val px = intArrayOf(argb(10, 128, 240))
        val copy = px.copyOf()
        applyPixelPipeline(px, 1, 1, profile(ditherMode = com.komgareader.domain.model.DitherMode.ORDERED, ditherLevels = 256))
        assertTrue(px.contentEquals(copy), "256 levels ≈ no quantization")
    }
```

- [ ] **Step 2: Run test, expect red**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.color.PixelPipelineTest" -q`
Expected: FAIL — dither not implemented (pixels unchanged).

- [ ] **Step 3: Add the dither stages**

In `applyPixelPipeline` at the end (after unsharp) insert:

```kotlin
    when (profile.ditherMode) {
        com.komgareader.domain.model.DitherMode.FLOYD_STEINBERG -> applyFloydSteinberg(px, width, height, profile.ditherLevels)
        com.komgareader.domain.model.DitherMode.ORDERED -> applyOrdered(px, width, height, profile.ditherLevels)
        com.komgareader.domain.model.DitherMode.NONE -> {}
    }
```

Helper functions at the end of the file:

```kotlin
/** Quantizes a 0..255 value onto [levels] evenly distributed levels. */
private fun quantize(value: Int, levels: Int): Int {
    if (levels >= 256) return value.coerceIn(0, 255)
    val step = 255f / (levels - 1)
    return (Math.round(value / step) * step).roundToInt().coerceIn(0, 255)
}

/** Floyd-Steinberg-error diffusion pro channel (sequential). */
private fun applyFloydSteinberg(px: IntArray, width: Int, height: Int, levels: Int) {
    if (levels >= 256) return
    val ch = intArrayOf(16, 8, 0) // R, G, B Shift
    for (shift in ch) {
        val buf = FloatArray(px.size) { ((px[it] shr shift) and 0xFF).toFloat() }
        for (y in 0 until height) {
            for (x in 0 until width) {
                val i = y * width + x
                val old = buf[i].roundToInt().coerceIn(0, 255)
                val new = quantize(old, levels)
                val err = buf[i] - new
                buf[i] = new.toFloat()
                if (x + 1 < width) buf[i + 1] += err * 7f / 16f
                if (y + 1 < height) {
                    if (x > 0) buf[i + width - 1] += err * 3f / 16f
                    buf[i + width] += err * 5f / 16f
                    if (x + 1 < width) buf[i + width + 1] += err * 1f / 16f
                }
            }
        }
        val mask = (0xFF shl shift).inv()
        for (i in px.indices) {
            val v = buf[i].roundToInt().coerceIn(0, 255)
            px[i] = (px[i] and mask) or (v shl shift)
        }
    }
}

/** Ordered (Bayer 4x4) dithering per channel — parallelizable, deterministic. */
private fun applyOrdered(px: IntArray, width: Int, height: Int, levels: Int) {
    if (levels >= 256) return
    // normalized 4x4-Bayer-Matrix, centered auf 0 (area -0.5..0.5).
    val bayer = arrayOf(
        intArrayOf(0, 8, 2, 10), intArrayOf(12, 4, 14, 6),
        intArrayOf(3, 11, 1, 9), intArrayOf(15, 7, 13, 5),
    )
    val step = 255f / (levels - 1)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val i = y * width + x
            val t = (bayer[y and 3][x and 3] / 16f - 0.5f) * step
            val a = px[i] and -0x1000000
            val r = quantize((((px[i] shr 16) and 0xFF) + t).roundToInt().coerceIn(0, 255), levels)
            val g = quantize((((px[i] shr 8) and 0xFF) + t).roundToInt().coerceIn(0, 255), levels)
            val b = quantize(((px[i] and 0xFF) + t).roundToInt().coerceIn(0, 255), levels)
            px[i] = a or (r shl 16) or (g shl 8) or b
        }
    }
}
```

- [ ] **Step 4: Run tests, expect green + whole domain module**

Run: `./gradlew :domain:test -q`
Expected: PASS (all domain tests incl. ColorFilterMatrixTest, PixelPipelineTest, ColorProfileTest).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/color/PixelPipeline.kt domain/src/test/kotlin/com/komgareader/domain/color/PixelPipelineTest.kt && git commit -m "feat(domain): Dithering (Floyd-Steinberg + Ordered/Bayer)"
```

---

## Task 7: Data — ColorProfileEntity + mappers with phase-2 columns

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/Entities.kt:52-61`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomColorProfileRepository.kt:40-44`
- Test: `data/src/test/kotlin/com/komgareader/data/repository/RoomColorProfileRepositoryTest.kt`

- [ ] **Step 1: Add failing test**

Open `data/src/test/kotlin/com/komgareader/data/repository/RoomColorProfileRepositoryTest.kt`, find an existing CRUD test and add a round-trip test for the new fields (inside the test class):

```kotlin
    @Test
    fun `upsert and observeAll preserve the phase-2 fields`() = runTest {
        val id = repo.upsert(
            ColorProfile(
                id = 0, name = "P2", saturation = 1f, contrast = 1f, brightness = 0f,
                blackPoint = 0.1f, whitePoint = 0.9f, gamma = 1.3f,
                sharpenAmount = 0.5f, sharpenRadius = 2,
                ditherMode = DitherMode.FLOYD_STEINBERG, ditherLevels = 8, builtIn = false,
            ),
        )
        val loaded = repo.observeAll().first().first { it.id == id }
        assertEquals(0.1f, loaded.blackPoint)
        assertEquals(0.9f, loaded.whitePoint)
        assertEquals(1.3f, loaded.gamma)
        assertEquals(0.5f, loaded.sharpenAmount)
        assertEquals(2, loaded.sharpenRadius)
        assertEquals(DitherMode.FLOYD_STEINBERG, loaded.ditherMode)
        assertEquals(8, loaded.ditherLevels)
    }
```

Make sure the imports `com.komgareader.domain.model.DitherMode` and `com.komgareader.domain.model.ColorProfile` are present (add if needed).

- [ ] **Step 2: Run test, expect red**

Run: `./gradlew :data:test --tests "com.komgareader.data.repository.RoomColorProfileRepositoryTest" -q`
Expected: FAIL — compile error (new fields do not exist in entity/mappers).

- [ ] **Step 3: Entity extend**

replace `ColorProfileEntity` in `data/src/main/kotlin/com/komgareader/data/db/Entities.kt`:

```kotlin
/** Persisted E-Ink color-filter profile. */
@Entity(tableName = "color_profiles")
data class ColorProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    val blackPoint: Float = 0f,
    val whitePoint: Float = 1f,
    val gamma: Float = 1f,
    val sharpenAmount: Float = 0f,
    val sharpenRadius: Int = 1,
    val ditherMode: String = "NONE",
    val ditherLevels: Int = 16,
    val builtIn: Boolean,
)
```

- [ ] **Step 4: Mapper extend**

Replace both mapper functions at the end of `RoomColorProfileRepository.kt`:

```kotlin
private fun ColorProfileEntity.toDomain() = ColorProfile(
    id = id, name = name, saturation = saturation, contrast = contrast, brightness = brightness,
    blackPoint = blackPoint, whitePoint = whitePoint, gamma = gamma,
    sharpenAmount = sharpenAmount, sharpenRadius = sharpenRadius,
    ditherMode = runCatching { DitherMode.valueOf(ditherMode) }.getOrDefault(DitherMode.NONE),
    ditherLevels = ditherLevels, builtIn = builtIn,
)

private fun ColorProfile.toEntity() = ColorProfileEntity(
    id = id, name = name, saturation = saturation, contrast = contrast, brightness = brightness,
    blackPoint = blackPoint, whitePoint = whitePoint, gamma = gamma,
    sharpenAmount = sharpenAmount, sharpenRadius = sharpenRadius,
    ditherMode = ditherMode.name, ditherLevels = ditherLevels, builtIn = builtIn,
)
```

Add the import at the top: `import com.komgareader.domain.model.DitherMode`.

- [ ] **Step 5: Run tests, expect green**

Run: `./gradlew :data:test --tests "com.komgareader.data.repository.RoomColorProfileRepositoryTest" -q`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/Entities.kt data/src/main/kotlin/com/komgareader/data/repository/RoomColorProfileRepository.kt data/src/test/kotlin/com/komgareader/data/repository/RoomColorProfileRepositoryTest.kt && git commit -m "feat(data): ColorProfileEntity + mapper gain phase-2 columns"
```

---

## Task 8: Data — Room v7→v8-Migration + demo built-in seed

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt:6-11,39`
- Modify: `data/src/androidTest/kotlin/com/komgareader/data/ColorProfileSeedTest.kt`

- [ ] **Step 1: Add failing test (seed expectation)**

In `ColorProfileSeedTest.kt` add a test that expects the new built-in (inside the class). Use the existing DAO access (`db.colorProfileDao()`):

```kotlin
    @Test
    fun freshInstall_containsDemoBuiltinFull() = runBlocking {
        val all = db.colorProfileDao().observeAll().first()
        val full = all.firstOrNull { it.name == "Boox Go Color 7 — Full" }
        assertTrue(full != null && full.builtIn)
        // Phase-2 default values of the demo profile:
        assertEquals(1.2f, full!!.gamma)
        assertTrue(full.sharpenAmount > 0f)
    }
```

Make sure `import org.junit.Assert.assertEquals` and `kotlinx.coroutines.flow.first` are present.

- [ ] **Step 2: Run test, expect red**

Run: `./gradlew :data:connectedDebugAndroidTest --tests "com.komgareader.data.ColorProfileSeedTest" -q`
Expected: FAIL — demo built-in missing. (Requires running emulator `eink_test`.)

- [ ] **Step 3: seedColorProfiles + Migration + Version**

In `AppDatabase.kt`: `version = 7` → `version = 8`.

Replace `seedColorProfiles` (full column list + new built-in):

```kotlin
private fun seedColorProfiles(db: SupportSQLiteDatabase) {
    val cols = "(`id`,`name`,`saturation`,`contrast`,`brightness`,`blackPoint`,`whitePoint`,`gamma`,`sharpenAmount`,`sharpenRadius`,`ditherMode`,`ditherLevels`,`builtIn`)"
    db.execSQL("INSERT OR REPLACE INTO `color_profiles` $cols VALUES (1,'Aus',1.0,1.0,0.0,0.0,1.0,1.0,0.0,1,'NONE',16,1)")
    db.execSQL("INSERT OR REPLACE INTO `color_profiles` $cols VALUES (2,'Boox Go Color 7 Gen2',1.4,1.15,0.05,0.0,1.0,1.0,0.0,1,'NONE',16,1)")
    db.execSQL("INSERT OR REPLACE INTO `color_profiles` $cols VALUES (3,'Boox Go Color 7 — Full',1.4,1.15,0.05,0.05,0.95,1.2,0.6,1,'NONE',16,1)")
    db.execSQL("INSERT OR REPLACE INTO `settings` (`key`,`value`) VALUES ('active_color_profile_id','2')")
}
```

Add the new migration after `MIGRATION_6_7`:

```kotlin
/**
 * v7 → v8: phase-2 pixel-pipeline columns (Levels/Gamma/Unsharp/Dither) with neutral defaults
 * — existing profiles therefore remain unchanged. Additionally seeds the demo built-in
 * "Boox Go Color 7 — Full". The active pointer is NOT changed.
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `blackPoint` REAL NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `whitePoint` REAL NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `gamma` REAL NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `sharpenAmount` REAL NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `sharpenRadius` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `ditherMode` TEXT NOT NULL DEFAULT 'NONE'")
        db.execSQL("ALTER TABLE `color_profiles` ADD COLUMN `ditherLevels` INTEGER NOT NULL DEFAULT 16")
        db.execSQL(
            "INSERT OR REPLACE INTO `color_profiles` " +
                "(`id`,`name`,`saturation`,`contrast`,`brightness`,`blackPoint`,`whitePoint`,`gamma`,`sharpenAmount`,`sharpenRadius`,`ditherMode`,`ditherLevels`,`builtIn`) " +
                "VALUES (3,'Boox Go Color 7 — Full',1.4,1.15,0.05,0.05,0.95,1.2,0.6,1,'NONE',16,1)",
        )
    }
}
```

- [ ] **Step 4: Register migration in DI**

In `DataModule.kt`: add import `import com.komgareader.data.db.MIGRATION_7_8` and extend the `addMigrations` line:

```kotlin
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
```

- [ ] **Step 5: Run tests, expect green**

Run: `./gradlew :data:connectedDebugAndroidTest --tests "com.komgareader.data.ColorProfileSeedTest" -q`
Expected: PASS (fresh install contains the demo built-in with gamma=1.2, sharpenAmount>0).

- [ ] **Step 6: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt data/src/main/kotlin/com/komgareader/data/di/DataModule.kt data/src/androidTest/kotlin/com/komgareader/data/ColorProfileSeedTest.kt && git commit -m "feat(data): Room v7→v8 — phase-2 columns + demo built-in Boox Go Color 7 — Full"
```

---

## Task 9: App — Coil transformation + reader wrapper + LocalColorProfile

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/color/ColorPipelineTransformation.kt`
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/FilteredReaderImage.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/FilteredImage.kt:23-25`
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt:85-89`

- [ ] **Step 1: Coil transformation create**

Create `app/src/main/kotlin/com/komgareader/app/color/ColorPipelineTransformation.kt`:

```kotlin
package com.komgareader.app.color

import android.graphics.Bitmap
import coil.size.Size
import coil.transform.Transformation
import com.komgareader.domain.color.applyPixelPipeline
import com.komgareader.domain.model.ColorProfile

/**
 * Coil transformation: applies the full E-Ink pixel pipeline ([applyPixelPipeline]) to the
 * to the decoded page bitmap. Only attached to reader page requests (never to covers). The
 * [cacheKey] contains all profile values → Coil caches the result per image+profile (compute once).
 */
class ColorPipelineTransformation(private val profile: ColorProfile) : Transformation {

    override val cacheKey: String = "colorpipe:" + listOf(
        profile.saturation, profile.contrast, profile.brightness,
        profile.blackPoint, profile.whitePoint, profile.gamma,
        profile.sharpenAmount, profile.sharpenRadius, profile.ditherMode, profile.ditherLevels,
    ).joinToString(":")

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val bmp = if (input.config == Bitmap.Config.ARGB_8888 && input.isMutable) input
        else input.copy(Bitmap.Config.ARGB_8888, true)
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        applyPixelPipeline(px, w, h, profile)
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        return bmp
    }

    override fun equals(other: Any?) = other is ColorPipelineTransformation && other.cacheKey == cacheKey
    override fun hashCode() = cacheKey.hashCode()
}
```

- [ ] **Step 2: reader wrapper + LocalColorProfile create**

Create `app/src/main/kotlin/com/komgareader/app/ui/components/FilteredReaderImage.kt`:

```kotlin
package com.komgareader.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.komgareader.app.color.ColorPipelineTransformation
import com.komgareader.domain.color.applyPixelPipeline
import com.komgareader.domain.model.ColorProfile

/**
 * Active profile for the reader path. Provided in MainActivity. Covers keep reading
 * [LocalImageFilter] (GPU matrix only); reader wrappers read THIS to decide on the full pixel
 * pipeline.
 */
val LocalColorProfile = staticCompositionLocalOf { ColorProfile.OFF }

/**
 * Coil `AsyncImage` for **reader pages**. When the active profile requires [ColorProfile.needsPixelPipeline],
 * the full pixel pipeline runs as a Coil transformation (colorFilter = null, since the
 * includes the linear stage). Otherwise only the cheap GPU matrix (like covers).
 * [profileOverride] overrides the active profile (live preview in the editor).
 */
@Composable
fun FilteredReaderAsyncImage(
    model: ImageRequest,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    profileOverride: ColorProfile? = null,
) {
    val profile = profileOverride ?: LocalColorProfile.current
    if (profile.needsPixelPipeline) {
        val req = remember(model, profile) {
            model.newBuilder().transformations(ColorPipelineTransformation(profile)).build()
        }
        AsyncImage(model = req, contentDescription = contentDescription, contentScale = contentScale, colorFilter = null, modifier = modifier)
    } else {
        AsyncImage(model = model, contentDescription = contentDescription, contentScale = contentScale, colorFilter = profile.toColorFilterOrNull(), modifier = modifier)
    }
}

/**
 * Compose `Image` for **MuPDF reader pages** (EPUB/PDF). Processes the bitmap pixel by pixel,
 * if the active profile requires it; else GPU matrix. Processing is cached on (bitmap, profile)
 * — no recomputation per recomposition.
 */
@Composable
fun FilteredReaderImage(
    bitmap: Bitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    profileOverride: ColorProfile? = null,
) {
    val profile = profileOverride ?: LocalColorProfile.current
    if (profile.needsPixelPipeline) {
        val processed = remember(bitmap, profile) {
            val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            val w = out.width; val h = out.height
            val px = IntArray(w * h)
            out.getPixels(px, 0, w, 0, 0, w, h)
            applyPixelPipeline(px, w, h, profile)
            out.setPixels(px, 0, w, 0, 0, w, h)
            out.asImageBitmap()
        }
        Image(bitmap = processed, contentDescription = contentDescription, contentScale = contentScale, colorFilter = null, modifier = modifier)
    } else {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = contentDescription, contentScale = contentScale, colorFilter = profile.toColorFilterOrNull(), modifier = modifier)
    }
}
```

- [ ] **Step 3: Switch toColorFilterOrNull to isLinearNeutral**

In `app/src/main/kotlin/com/komgareader/app/ui/components/FilteredImage.kt` change the function so that covers only get the linear matrix even when phase-2 fields are set:

```kotlin
/** Converts a profile into a ColorFilter (linear part only) — or `null` if linearly neutral. */
fun ColorProfile.toColorFilterOrNull(): ColorFilter? =
    if (isLinearNeutral) null
    else ColorFilter.colorMatrix(ColorMatrix(buildColorMatrix(saturation, contrast, brightness)))
```

- [ ] **Step 4: LocalColorProfile in MainActivity provide**

In `MainActivity.kt` add the import `import com.komgareader.app.ui.components.LocalColorProfile` and add one line in the `CompositionLocalProvider`:

```kotlin
            CompositionLocalProvider(
                LocalStrings provides stringsFor(language),
                LocalEinkMode provides isEink,
                LocalImageFilter provides activeColorProfile.toColorFilterOrNull(),
                LocalColorProfile provides activeColorProfile,
            ) {
```

- [ ] **Step 5: Check build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/color/ColorPipelineTransformation.kt app/src/main/kotlin/com/komgareader/app/ui/components/FilteredReaderImage.kt app/src/main/kotlin/com/komgareader/app/ui/components/FilteredImage.kt app/src/main/kotlin/com/komgareader/app/MainActivity.kt && git commit -m "feat(app): Coil-Pipeline-Transformation + reader wrapper + LocalColorProfile"
```

---

## Task 10: App — switch reader screens to reader wrappers

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/PagedReaderScreen.kt:30,86-91`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/WebtoonReaderScreen.kt:35,131`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/EpubReaderScreen.kt:4,70-75`

- [ ] **Step 1: PagedReaderScreen switch over**

Replace import `com.komgareader.app.ui.components.FilteredAsyncImage` with `com.komgareader.app.ui.components.FilteredReaderAsyncImage`. Rename the call `FilteredAsyncImage(...)` (line ~86) to `FilteredReaderAsyncImage(...)` (same parameters):

```kotlin
            FilteredReaderAsyncImage(
                model = request,
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
```

- [ ] **Step 2: WebtoonReaderScreen switch over**

Import `FilteredAsyncImage` → `FilteredReaderAsyncImage`; rename the `FilteredAsyncImage(...)` call (line ~131) accordingly. Leave parameters unchanged.

- [ ] **Step 3: EpubReaderScreen switch over**

Import `com.komgareader.app.ui.components.FilteredImage` → `com.komgareader.app.ui.components.FilteredReaderImage`. Change the call (line ~70) — `FilteredReaderImage` takes the **android.graphics.Bitmap** directly (not `asImageBitmap()`):

```kotlin
                if (bmp != null) {
                    FilteredReaderImage(
                        bitmap = bmp!!,
                        contentDescription = "Page ${pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
```

Remove the now-unused import `androidx.compose.ui.graphics.asImageBitmap` (line 23) if it is not used anywhere else in the file.

- [ ] **Step 4: Check build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/PagedReaderScreen.kt app/src/main/kotlin/com/komgareader/app/ui/reader/WebtoonReaderScreen.kt app/src/main/kotlin/com/komgareader/app/ui/reader/EpubReaderScreen.kt && git commit -m "feat(app): reader pages (Paged/Webtoon/EPUB) through the pixel pipeline"
```

---

## Task 11: App — i18n keys for phase 2

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt` (Interface ~98-114, DE ~215-231, EN ~332-348)

- [ ] **Step 1: Add interface keys**

In the Strings interface, add after `val colorFilterNextImage: String`:

```kotlin
    val colorFilterAdvanced: String
    val colorFilterBlackPoint: String
    val colorFilterWhitePoint: String
    val colorFilterGamma: String
    val colorFilterSharpen: String
    val colorFilterSharpenRadius: String
    val colorFilterDither: String
    val colorFilterDitherNone: String
    val colorFilterDitherFloyd: String
    val colorFilterDitherOrdered: String
    val colorFilterDitherLevels: String
    val colorFilterReaderOnlyHint: String
```

- [ ] **Step 2: Add DE values**

In the German object after `override val colorFilterNextImage`:

```kotlin
    override val colorFilterAdvanced = "Advanced"
    override val colorFilterBlackPoint = "Black point"
    override val colorFilterWhitePoint = "White point"
    override val colorFilterGamma = "Gamma"
    override val colorFilterSharpen = "Sharpen"
    override val colorFilterSharpenRadius = "Sharpen radius"
    override val colorFilterDither = "Dithering"
    override val colorFilterDitherNone = "Off"
    override val colorFilterDitherFloyd = "Floyd-Steinberg"
    override val colorFilterDitherOrdered = "Ordered"
    override val colorFilterDitherLevels = "Levels"
    override val colorFilterReaderOnlyHint = "Applies only while reading, not to library covers. Increases battery use."
```

- [ ] **Step 3: Add EN values**

In the English object after `override val colorFilterNextImage = "Next"`:

```kotlin
    override val colorFilterAdvanced = "Advanced"
    override val colorFilterBlackPoint = "Black point"
    override val colorFilterWhitePoint = "White point"
    override val colorFilterGamma = "Gamma"
    override val colorFilterSharpen = "Sharpen"
    override val colorFilterSharpenRadius = "Sharpen radius"
    override val colorFilterDither = "Dithering"
    override val colorFilterDitherNone = "Off"
    override val colorFilterDitherFloyd = "Floyd-Steinberg"
    override val colorFilterDitherOrdered = "Ordered"
    override val colorFilterDitherLevels = "Levels"
    override val colorFilterReaderOnlyHint = "Applies only while reading, not to library covers. Increases battery use."
```

- [ ] **Step 4: Check build (compile-time DE/EN parity)**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL (a key missing in one language → compile error).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt && git commit -m "feat(app): i18n keys for color-filter phase 2 (DE+EN)"
```

---

## Task 12: App — ColorFilterViewModel with phase-2 editor values

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterViewModel.kt`

- [ ] **Step 1: EditState extend**

replace the `EditState`-data-class:

```kotlin
/** Editor values (live, not yet persisted). */
data class EditState(
    val baseProfileId: Long,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    val blackPoint: Float,
    val whitePoint: Float,
    val gamma: Float,
    val sharpenAmount: Float,
    val sharpenRadius: Int,
    val ditherMode: DitherMode,
    val ditherLevels: Int,
    val builtIn: Boolean,
)
```

Add import `import com.komgareader.domain.model.DitherMode`.

- [ ] **Step 2: beginEdit / beginNewProfile extend**

Replace both functions:

```kotlin
    /** Open the editor with the values of [profile]. */
    fun beginEdit(profile: ColorProfile) {
        _edit.value = EditState(
            baseProfileId = profile.id, name = profile.name,
            saturation = profile.saturation, contrast = profile.contrast, brightness = profile.brightness,
            blackPoint = profile.blackPoint, whitePoint = profile.whitePoint, gamma = profile.gamma,
            sharpenAmount = profile.sharpenAmount, sharpenRadius = profile.sharpenRadius,
            ditherMode = profile.ditherMode, ditherLevels = profile.ditherLevels, builtIn = profile.builtIn,
        )
    }

    /** Open a new, editable draft (baseProfileId = 0), pre-filled from the active profile. */
    fun beginNewProfile() {
        val base = active.value
        _edit.value = EditState(
            baseProfileId = 0L, name = "",
            saturation = base.saturation, contrast = base.contrast, brightness = base.brightness,
            blackPoint = base.blackPoint, whitePoint = base.whitePoint, gamma = base.gamma,
            sharpenAmount = base.sharpenAmount, sharpenRadius = base.sharpenRadius,
            ditherMode = base.ditherMode, ditherLevels = base.ditherLevels, builtIn = false,
        )
    }
```

- [ ] **Step 3: Add update functions**

After the existing `updateBrightness` line, insert:

```kotlin
    fun updateBlackPoint(delta: Float) = mutate { it.copy(blackPoint = clamp(it.blackPoint + delta, 0f, 0.4f)) }
    fun updateWhitePoint(delta: Float) = mutate { it.copy(whitePoint = clamp(it.whitePoint + delta, 0.6f, 1f)) }
    fun updateGamma(delta: Float) = mutate { it.copy(gamma = clamp(it.gamma + delta, 0.4f, 2.5f)) }
    fun updateSharpen(delta: Float) = mutate { it.copy(sharpenAmount = clamp(it.sharpenAmount + delta, 0f, 2f)) }
    fun updateSharpenRadius(delta: Int) = mutate { it.copy(sharpenRadius = (it.sharpenRadius + delta).coerceIn(1, 3)) }
    fun setDitherMode(mode: DitherMode) = mutate { it.copy(ditherMode = mode) }
    fun updateDitherLevels(delta: Int) = mutate { it.copy(ditherLevels = (it.ditherLevels + delta).coerceIn(2, 64)) }
```

- [ ] **Step 4: saveAsNew / updateExisting extend**

Replace both functions so the new fields are persisted:

```kotlin
    /** Save current editor values as a new custom profile and set it active. */
    fun saveAsNew(name: String) = viewModelScope.launch {
        val e = _edit.value ?: return@launch
        val id = colorProfiles.upsert(e.toProfile(id = 0L, name = name.ifBlank { "profiles" }))
        colorProfiles.setActive(id)
        _edit.value = null
    }

    /** Update an existing custom profile. */
    fun updateExisting() = viewModelScope.launch {
        val e = _edit.value ?: return@launch
        if (e.builtIn) return@launch
        colorProfiles.upsert(e.toProfile(id = e.baseProfileId, name = e.name))
        _edit.value = null
    }

    private fun EditState.toProfile(id: Long, name: String) = ColorProfile(
        id = id, name = name, saturation = saturation, contrast = contrast, brightness = brightness,
        blackPoint = blackPoint, whitePoint = whitePoint, gamma = gamma,
        sharpenAmount = sharpenAmount, sharpenRadius = sharpenRadius,
        ditherMode = ditherMode, ditherLevels = ditherLevels, builtIn = false,
    )
```

- [ ] **Step 5: Check build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterViewModel.kt && git commit -m "feat(app): ColorFilterViewModel — phase-2 editor values + persistence"
```

---

## Task 13: App — UI "Advanced" section + dither + preview on full pipeline

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterSettingsContent.kt`

- [ ] **Step 1: Switch preview cover to the full pipeline**

In the composable, extend the preview `previewProfile` construction (line ~98) to all fields and replace the `FilteredAsyncImage` call with `FilteredReaderAsyncImage` with `profileOverride`. Replace the block:

```kotlin
        val previewProfile = edit?.let {
            ColorProfile(
                id = it.baseProfileId, name = it.name,
                saturation = it.saturation, contrast = it.contrast, brightness = it.brightness,
                blackPoint = it.blackPoint, whitePoint = it.whitePoint, gamma = it.gamma,
                sharpenAmount = it.sharpenAmount, sharpenRadius = it.sharpenRadius,
                ditherMode = it.ditherMode, ditherLevels = it.ditherLevels, builtIn = it.builtIn,
            )
        } ?: active
```

and the image call:

```kotlin
                FilteredReaderAsyncImage(
                    model = request,
                    contentDescription = s.colorFilterPreview,
                    contentScale = ContentScale.Crop,
                    profileOverride = previewProfile,
                    modifier = Modifier
                        .height(240.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)),
                )
```

Adjust imports: `com.komgareader.app.ui.components.FilteredAsyncImage` → `com.komgareader.app.ui.components.FilteredReaderAsyncImage`; remove the now-unused import `com.komgareader.app.ui.components.toColorFilterOrNull`. Add import `com.komgareader.domain.model.DitherMode`.

- [ ] **Step 2: Add the "Advanced" section in the editor**

In the editor block (`edit?.takeIf { !it.builtIn }?.let { e ->`), after the `CompactStepperRow` for brightness (line ~231) and **before** the action `Row`, insert:

```kotlin
                SectionHeader(s.colorFilterAdvanced)
                CompactStepperRow(s.colorFilterBlackPoint, format(e.blackPoint),
                    { viewModel.updateBlackPoint(-STEP) }, { viewModel.updateBlackPoint(STEP) })
                CompactStepperRow(s.colorFilterWhitePoint, format(e.whitePoint),
                    { viewModel.updateWhitePoint(-STEP) }, { viewModel.updateWhitePoint(STEP) })
                CompactStepperRow(s.colorFilterGamma, format(e.gamma),
                    { viewModel.updateGamma(-STEP) }, { viewModel.updateGamma(STEP) })
                CompactStepperRow(s.colorFilterSharpen, format(e.sharpenAmount),
                    { viewModel.updateSharpen(-0.1f) }, { viewModel.updateSharpen(0.1f) })
                CompactStepperRow(s.colorFilterSharpenRadius, e.sharpenRadius.toString(),
                    { viewModel.updateSharpenRadius(-1) }, { viewModel.updateSharpenRadius(1) })
                DitherSelectorRow(
                    selected = e.ditherMode,
                    labels = Triple(s.colorFilterDitherNone, s.colorFilterDitherFloyd, s.colorFilterDitherOrdered),
                    label = s.colorFilterDither,
                    onSelect = { viewModel.setDitherMode(it) },
                )
                if (e.ditherMode != DitherMode.NONE) {
                    CompactStepperRow(s.colorFilterDitherLevels, e.ditherLevels.toString(),
                        { viewModel.updateDitherLevels(-2) }, { viewModel.updateDitherLevels(2) })
                }
                Text(
                    s.colorFilterReaderOnlyHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
```

- [ ] **Step 3: Add the DitherSelectorRow composable**

At the end of the file (next to the other private composables), add:

```kotlin
/** Dither selection as three bordered segments (Off / Floyd-Steinberg / Ordered) — E-Ink flat. */
@Composable
private fun DitherSelectorRow(
    selected: com.komgareader.domain.model.DitherMode,
    labels: Triple<String, String, String>,
    label: String,
    onSelect: (com.komgareader.domain.model.DitherMode) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        val modes = listOf(
            com.komgareader.domain.model.DitherMode.NONE to labels.first,
            com.komgareader.domain.model.DitherMode.FLOYD_STEINBERG to labels.second,
            com.komgareader.domain.model.DitherMode.ORDERED to labels.third,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            modes.forEach { (mode, text) ->
                val active = mode == selected
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (active) Modifier.background(MaterialTheme.colorScheme.primary)
                            else Modifier.border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
                        )
                        .clickable { onSelect(mode) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
```

Add the imports `androidx.compose.foundation.background` (if not present).

- [ ] **Step 4: Extend the info dialog with phase-2 values**

In the `infoProfile?.let { p -> EinkInfoDialog(...)` block, add after the three existing `InfoValueRow`s:

```kotlin
            InfoValueRow(s.colorFilterBlackPoint, format(p.blackPoint))
            InfoValueRow(s.colorFilterWhitePoint, format(p.whitePoint))
            InfoValueRow(s.colorFilterGamma, format(p.gamma))
            InfoValueRow(s.colorFilterSharpen, format(p.sharpenAmount))
            InfoValueRow(s.colorFilterDither, when (p.ditherMode) {
                DitherMode.NONE -> s.colorFilterDitherNone
                DitherMode.FLOYD_STEINBERG -> s.colorFilterDitherFloyd
                DitherMode.ORDERED -> s.colorFilterDitherOrdered
            })
```

- [ ] **Step 5: Check build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterSettingsContent.kt && git commit -m "feat(app): color-filter editor — Advanced section (Levels/Gamma/Sharpen/Dither) + full preview"
```

---

## Task 14: Verification (build, tests, E2E on emulator)

**Files:** none (verification).

- [ ] **Step 1: Full build + all JVM unit tests**

Run: `./gradlew :domain:test :data:test :app:assembleDebug -q`
Expected: BUILD SUCCESSFUL, all tests green.

- [ ] **Step 2: Room migration/seed test (emulator)**

Run: `./gradlew :data:connectedDebugAndroidTest --tests "com.komgareader.data.ColorProfileSeedTest" -q`
Expected: PASS.

- [ ] **Step 3: App install + DB frisch seed**

Run: `./gradlew :app:installDebug -q && adb shell pm clear com.komgareader.app`
Expected: Success; fresh DB contains built-ins incl. "Boox Go Color 7 — Full".

- [ ] **Step 4: Visual verification (screenshots)**

Manual/via adb: open app → Settings → Color filter. Activate "Boox Go Color 7 — Full", gear → editor: change Gamma/Sharpen/Dither, **preview cover updates live with the full pipeline**. Then open a series and read (Paged + EPUB) → page visibly processed. Back to the library → **covers NOT pixel-processed** (linear matrix only, scrolling smooth).

Run (screenshots): `adb exec-out screencap -p > /tmp/p2_settings.png` and `adb exec-out screencap -p > /tmp/p2_reader.png`
Expected: preview shows the effect; reader page filtered; library covers unchanged.

- [ ] **Step 5: Deploy on the real Boox (E-Ink real-world impression + battery)**

Run: `./gradlew :app:installDebug -q` (Boox via USB; `install -r` keeps the data)
Expected: user checks the Kaleido real-world impression and battery behavior — the actual purpose of the feature.

- [ ] **Step 6: Skill note (optional, only on new insight)**

If a non-obvious E-ink/pipeline insight comes up during the build: add to `.claude/skills/komga-eink-color-filter/SKILL.md` (phase-2 section: kernel stage order, cover-vs-reader separation, Coil cacheKey pitfall).

---

## Self-review notes (from the plan author)

- **Spec coverage:** Gamma (T3/T4), Levels (T4), Unsharp (T5), Dither both modes (T6), `ColorProfile` fields (T2), Room v7→v8 + demo built-in (T7/T8), cover-linear-only separation (T9 `toColorFilterOrNull`→`isLinearNeutral`, reader wrappers), reader all 3 viewers (T10), live preview full pipeline (T13), i18n (T11), tests (T2–T8), E2E (T14). Complete.
- **Type consistency:** `applyPixelPipeline(IntArray, Int, Int, ColorProfile)`, `buildGammaLut(Float): IntArray`, `ColorPipelineTransformation(ColorProfile)`, `FilteredReaderAsyncImage(model, …, profileOverride)`, `FilteredReaderImage(bitmap: Bitmap, …, profileOverride)`, `LocalColorProfile: ColorProfile`, `DitherMode` — used identically across all tasks.
- **No placeholders:** every code step shows complete code.
```
