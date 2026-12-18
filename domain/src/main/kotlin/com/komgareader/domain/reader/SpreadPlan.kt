package com.komgareader.domain.reader

/**
 * Ein Pager-Slot im Doppelseiten-Modus: eine Liste von Seitenindizes in Leserichtung.
 * Ein Slot mit zwei Seiten wird nebeneinander (Landscape) gerendert, ein Slot mit einer
 * Seite (Cover, wide spread) allein.
 */
data class SpreadSlot(val pages: List<Int>) {
    val firstPage: Int get() = pages.first()
}

/**
 * Baut die Slot-Liste für den Doppelseiten-Modus.
 *
 * - [isWide] = Seite ist einQuerformat (fertige Doppelseite) → eigener Slot, nie in ein Paar gequetscht.
 * - [offset] = true: Seite 0 (Cover) steht allein rechts, Paarung beginnt bei Seite 1
 *   (typisch für RTL-Manga mit Cover/Colorpages). false: Paarung ab Seite 0.
 * - Nach einer breiten Seite wird die Paarung am nächsten Index fortgesetzt.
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

/** Slot-Index, der [pageIndex] enthält, oder 0 wenn leer. */
fun slotIndexForPage(slots: List<SpreadSlot>, pageIndex: Int): Int =
    slots.indexOfFirst { pageIndex in it.pages }.let { if (it < 0) 0 else it }
