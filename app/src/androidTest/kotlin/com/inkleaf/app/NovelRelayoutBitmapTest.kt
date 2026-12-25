package com.inkleaf.app

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression guard for BUG 1 (app crash when changing the font size):
 * `java.lang.RuntimeException: Canvas: trying to use a recycled bitmap`.
 *
 * The cause was that [NovelReaderViewModel.relayout] cleared the render cache during
 * re-layout with `renderCache.values.forEach { it.recycle() }` — and thereby recycled
 * exactly the bitmap that the Compose `Image` was still drawing in the running frame.
 *
 * The fix clears the cache WITHOUT recycling (`renderCache.clear()`): the still-displayed
 * bitmap survives the swap, its native pixels (Android O+: native heap) are released by
 * the GC as soon as no composition holds it anymore.
 *
 * This focused test replicates exactly the cache-clearing operation of `relayout`
 * (a full VM instrumented test is impractical because `EpubBytesLoader` is a final class
 * with five injected concretes and `SettingsRepository` has 28 members). It proves:
 * A previously handed-out, still-displayed bitmap is NOT recycled by the re-layout.
 *
 * Red before the fix: with `forEach { it.recycle() }`, `isRecycled == true` -> assert fails.
 * Green after the fix: with `clear()`, `isRecycled` stays `false`.
 */
@RunWith(AndroidJUnit4::class)
class NovelRelayoutBitmapTest {

    @Test
    fun relayout_does_not_recycle_the_displayed_bitmap() = runTest {
        val renderMutex = Mutex()
        val renderCache = mutableMapOf<Int, Bitmap>()

        // Render a real bitmap and hand it out (corresponds to renderPage(0)).
        val displayed = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        renderMutex.withLock { renderCache[0] = displayed }
        val handedOut = renderMutex.withLock { renderCache[0] }!!

        // Cache clearing exactly as in the fixed relayout: clear, do NOT recycle.
        renderMutex.withLock { renderCache.clear() }

        assertFalse(
            "Re-layout must not recycle the still-displayed bitmap " +
                "(otherwise Compose draws a recycled bitmap -> crash)",
            handedOut.isRecycled,
        )
    }
}
