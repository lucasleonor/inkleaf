package com.komgareader.domain.reader

/**
 * A pager slot in spread mode: a list of page indices in reading order.
 * A slot with two pages is rendered side by side (landscape); a slot with a single
 * page (cover, wide spread) is shown alone.
 */
data class SpreadSlot(val pages: List<Int>) {
    val firstPage: Int get() = pages.first()
}

/**
 * Builds the slot list for spread mode.
 *
 * - [isWide] = page is landscape (a finished double spread) → own slot, never squeezed into a pair.
 * - [offset] = true: page 0 (cover) stands alone on the right, pairing starts at page 1
 *   (typical for RTL manga with cover/color pages). false: pairing starts at page 0.
 * - After a wide page, pairing continues at the next index.
 */
fun buildSpreadSlots(
    pageCount: Int,
    isWide: (pageIndex: Int) -> Boolean,
    offset: Boolean = false,
): List<SpreadSlot> {
    if (pageCount <= 0) return emptyList()
    val slots = mutableListOf<SpreadSlot>()
    var i = 0
    if (offset) {
        slots += SpreadSlot(listOf(0))
        i = 1
    }
    while (i < pageCount) {
        if (isWide(i)) {
            slots += SpreadSlot(listOf(i))
            i += 1
        } else if (i + 1 < pageCount && !isWide(i + 1)) {
            slots += SpreadSlot(listOf(i, i + 1))
            i += 2
        } else {
            slots += SpreadSlot(listOf(i))
            i += 1
        }
    }
    return slots
}

/** Index of the slot containing [pageIndex], or 0 if the list is empty. */
fun slotIndexForPage(slots: List<SpreadSlot>, pageIndex: Int): Int =
    slots.indexOfFirst { pageIndex in it.pages }.let { if (it < 0) 0 else it }
