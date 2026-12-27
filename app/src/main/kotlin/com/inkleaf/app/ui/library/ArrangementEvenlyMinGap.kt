package com.inkleaf.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastRoundToInt
import com.inkleaf.app.ui.library.LibraryGridCalculator.Companion.SPACING
import kotlin.math.max

internal class ArrangementEvenlyMinGap(val minSpacing: Dp = SPACING) : Arrangement.HorizontalOrVertical {
    override val spacing: Dp = minSpacing

    override fun Density.arrange(
        totalSize: Int,
        sizes: IntArray,
        layoutDirection: LayoutDirection,
        outPositions: IntArray
    ) = if (layoutDirection == LayoutDirection.Ltr) {
        placeSpaceEvenly(totalSize, sizes, outPositions, reverseInput = false)
    } else {
        placeSpaceEvenly(totalSize, sizes, outPositions, reverseInput = true)
    }

    override fun Density.arrange(
        totalSize: Int,
        sizes: IntArray,
        outPositions: IntArray
    ) = placeSpaceEvenly(totalSize, sizes, outPositions, reverseInput = false)

    internal fun Density.placeSpaceEvenly(
        totalSize: Int,
        size: IntArray,
        outPosition: IntArray,
        reverseInput: Boolean
    ) {
        val consumedSize = size.fold(0) { a, b -> a + b }
        // totalSize/sizes are in px; the minimum gap must be compared in px too, not in dp
        val gapSize = max(minSpacing.toPx(), (totalSize - consumedSize).toFloat() / (size.size + 1))
        var current = gapSize
        size.forEachIndexed(reverseInput) { index, it ->
            outPosition[index] = current.fastRoundToInt()
            current += it.toFloat() + gapSize
        }
    }
    private inline fun IntArray.forEachIndexed(reversed: Boolean, action: (Int, Int) -> Unit) {
        if (!reversed) {
            forEachIndexed(action)
        } else {
            for (i in (size - 1) downTo 0) {
                action(i, get(i))
            }
        }
    }
}
