package com.inkleaf.render.crengine

import kotlin.test.Test
import kotlin.test.assertEquals

class PatchTransparentPixelsTest {

    @Test
    fun `transparent pixels become the opaque page background`() {
        val pixels = intArrayOf(0x00000000, 0x00121212, 0xFF121212.toInt(), 0xFFE8E8E8.toInt())
        patchTransparentPixels(pixels, 0xFF121212.toInt())
        assertEquals(0xFF121212.toInt(), pixels[0])
        assertEquals(0xFF121212.toInt(), pixels[1])
    }

    @Test
    fun `opaque pixels are left untouched`() {
        val pixels = intArrayOf(0xFF121212.toInt(), 0xFFE8E8E8.toInt(), 0x80000000.toInt())
        patchTransparentPixels(pixels, 0xFFFFFFFF.toInt())
        assertEquals(0xFF121212.toInt(), pixels[0])
        assertEquals(0xFFE8E8E8.toInt(), pixels[1])
        // Partially transparent (alpha 0x80) is NOT fully transparent -> untouched.
        assertEquals(0x80000000.toInt(), pixels[2])
    }

    @Test
    fun `empty array is a no-op`() {
        val pixels = intArrayOf()
        patchTransparentPixels(pixels, 0xFF121212.toInt())
        assertEquals(0, pixels.size)
    }
}
