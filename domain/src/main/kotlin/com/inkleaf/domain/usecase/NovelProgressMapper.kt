package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.ReadProgress
import kotlin.math.roundToInt

/**
 * Pure mapper between the device-independent novel reading share (0.0..1.0) and the
 * server sync / resume model.
 *
 * Novel layouts are reflowed: the "page" depends on the viewport and typography,
 * so it is NOT suitable as a cross-device sync value. Locally the crengine xpointer
 * (anchor) is the exact truth; to Komga only the coarse share is synced as percent.
 * Komga's REST progress is page-based ([ReadProgress.page]/[ReadProgress.totalPages]),
 * so the share is mapped onto a fixed percent grid, such that
 * `page / totalPages == fraction` applies (= totalProgression in percent).
 */
class NovelProgressMapper {

    /**
     * Maps the reading share [fraction] (0.0..1.0) to a [ReadProgress] with the
     * percent grid: [ReadProgress.totalPages] = 100, [ReadProgress.page] = percent
     * (1-based, because Komga pages start at 1). 100 % counts as completed.
     */
    fun toReadProgress(fraction: Float): ReadProgress {
        val clamped = fraction.coerceIn(0f, 1f)
        val page = (clamped * PERCENT_SCALE).roundToInt().coerceIn(1, PERCENT_SCALE)
        return ReadProgress(
            bookId = 0,
            page = page,
            totalPages = PERCENT_SCALE,
            completed = page == PERCENT_SCALE,
            updatedAt = 0,
        )
    }

    /**
     * Coarse resume share as fallback. If a local [anchor] (xpointer) exists,
     * the caller uses the EXACT `seekToAnchor` position and does not call this; without
     * an anchor only the %-reconstructed [fraction] remains (`seekToProgress`).
     */
    fun resumeFraction(anchor: String?, fraction: Float): Float =
        fraction.coerceIn(0f, 1f)

    private companion object {
        /** Percent grid: 100 steps → page == percent, totalPages == 100. */
        const val PERCENT_SCALE = 100
    }
}
