package com.inkleaf.domain.color

import kotlin.math.roundToInt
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
    fun `Gamma LUT fixes endpoints`() {
        val lut = buildGammaLut(2.2f)
        assertEquals(0, lut[0])
        assertEquals(255, lut[255])
    }

    @Test
    fun `gamma greater than 1 lifts the midtones`() {
        val lut = buildGammaLut(2.2f)
        assertTrue(lut[128] > 128, "lut[128]=${lut[128]} should be > 128")
    }

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF

    private fun profile(
        saturation: Float = 1f, contrast: Float = 1f, brightness: Float = 0f,
        blackPoint: Float = 0f, whitePoint: Float = 1f, gamma: Float = 1f,
        sharpenAmount: Float = 0f, sharpenRadius: Int = 1,
        ditherMode: com.inkleaf.domain.model.DitherMode = com.inkleaf.domain.model.DitherMode.NONE,
        ditherLevels: Int = 16,
    ) = com.inkleaf.domain.model.ColorProfile(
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
        val px = intArrayOf(argb(40, 128, 230))
        applyPixelPipeline(px, 1, 1, profile(blackPoint = 0.2f, whitePoint = 0.8f))
        assertEquals(0, r(px[0]), "40 < 51 => 0")
        assertEquals(255, b(px[0]), "230 > 204 => 255")
        assertTrue(g(px[0]) in 120..136, "g=${g(px[0])}")
    }

    @Test
    fun `linear part matches buildColorMatrix`() {
        val p = profile(saturation = 1.4f, contrast = 1.15f, brightness = 0.05f)
        val m = buildColorMatrix(1.4f, 1.15f, 0.05f)
        val rIn = 90; val gIn = 130; val bIn = 200
        val px = intArrayOf(argb(rIn, gIn, bIn))
        applyPixelPipeline(px, 1, 1, p)
        val expR = (m[0] * rIn + m[1] * gIn + m[2] * bIn + m[4]).roundToInt().coerceIn(0, 255)
        assertEquals(expR, r(px[0]), "R via Matrix")
    }

    @Test
    fun `gamma lifts a mid-gray pixel`() {
        val px = intArrayOf(argb(128, 128, 128))
        applyPixelPipeline(px, 1, 1, profile(gamma = 2.2f))
        assertTrue(r(px[0]) > 128 && g(px[0]) > 128 && b(px[0]) > 128)
    }

    @Test
    fun `unsharp mask increases the contrast at an edge`() {
        val px = intArrayOf(argb(100, 100, 100), argb(100, 100, 100), argb(160, 160, 160), argb(160, 160, 160))
        applyPixelPipeline(px, width = 4, height = 1, profile(sharpenAmount = 1.0f, sharpenRadius = 1))
        assertTrue(g(px[1]) < 100, "Edge pixel, dark side: ${g(px[1])} < 100")
        assertTrue(g(px[2]) > 160, "Edge pixel, light side: ${g(px[2])} > 160")
    }

    @Test
    fun `Floyd-Steinberg preserves the mean brightness of a gray field`() {
        val n = 16 * 16
        val px = IntArray(n) { argb(120, 120, 120) }
        applyPixelPipeline(px, 16, 16, profile(ditherMode = com.inkleaf.domain.model.DitherMode.FLOYD_STEINBERG, ditherLevels = 4))
        val mean = px.map { g(it) }.average()
        assertTrue(mean in 100.0..140.0, "mean=$mean")
    }

    @Test
    fun `ordered is deterministic`() {
        val a = IntArray(8 * 8) { argb(90, 130, 200) }
        val b = a.copyOf()
        val p = profile(ditherMode = com.inkleaf.domain.model.DitherMode.ORDERED, ditherLevels = 8)
        applyPixelPipeline(a, 8, 8, p)
        applyPixelPipeline(b, 8, 8, p)
        assertTrue(!a.contentEquals(IntArray(8 * 8) { argb(90, 130, 200) }), "dithering must change the input")
        assertTrue(a.contentEquals(b))
    }

    @Test
    fun `dither at 256 levels is nearly lossless`() {
        val px = intArrayOf(argb(10, 128, 240))
        val copy = px.copyOf()
        applyPixelPipeline(px, 1, 1, profile(ditherMode = com.inkleaf.domain.model.DitherMode.ORDERED, ditherLevels = 256))
        assertTrue(px.contentEquals(copy), "256 levels ≈ no quantization")
    }

    @Test
    fun `ordered produces a black-and-white pattern at 2 levels on mid-gray`() {
        val px = IntArray(4 * 4) { argb(128, 128, 128) }
        applyPixelPipeline(px, 4, 4, profile(ditherMode = com.inkleaf.domain.model.DitherMode.ORDERED, ditherLevels = 2))
        val reds = px.map { r(it) }.toSet()
        assertTrue(0 in reds && 255 in reds, "2-level ordered must produce 0 and 255, was $reds")
    }

    @Test
    fun `Floyd-Steinberg produces a black-and-white pattern at 2 levels on mid-gray`() {
        val px = IntArray(8 * 8) { argb(128, 128, 128) }
        applyPixelPipeline(px, 8, 8, profile(ditherMode = com.inkleaf.domain.model.DitherMode.FLOYD_STEINBERG, ditherLevels = 2))
        val reds = px.map { r(it) }.toSet()
        assertTrue(0 in reds && 255 in reds, "2-level FS must produce 0 and 255, was $reds")
    }
}
