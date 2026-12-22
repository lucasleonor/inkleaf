package com.komgareader.domain.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class SpreadPlanTest {

    @Test
    fun emptyWhenNoPages() {
        assertEquals(emptyList(), buildSpreadSlots(0, isWide = { false }))
    }

    @Test
    fun pairsFromStartWithoutOffset() {
        val slots = buildSpreadSlots(6, isWide = { false }, offset = false)
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4, 5)), slots.map { it.pages })
    }

    @Test
    fun offsetPutsCoverAloneAndShiftsPairing() {
        val slots = buildSpreadSlots(6, isWide = { false }, offset = true)
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4), listOf(5)), slots.map { it.pages })
    }

    @Test
    fun widePageGetsOwnSlotAndIsNotSqueezedIntoPair() {
        // page 2 is a wide spread image
        val slots = buildSpreadSlots(5, isWide = { it == 2 }, offset = false)
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3, 4)), slots.map { it.pages })
    }

    @Test
    fun widePageWithOffsetKeepsCoverSolo() {
        val slots = buildSpreadSlots(5, isWide = { it == 3 }, offset = true)
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3), listOf(4)), slots.map { it.pages })
    }

    @Test
    fun trailingSinglePageStaysSolo() {
        val slots = buildSpreadSlots(5, isWide = { false }, offset = false)
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), slots.map { it.pages })
    }

    @Test
    fun slotIndexForPageFindsContainingSlot() {
        val slots = buildSpreadSlots(6, isWide = { false }, offset = true)
        assertEquals(0, slotIndexForPage(slots, 0))
        assertEquals(1, slotIndexForPage(slots, 1))
        assertEquals(1, slotIndexForPage(slots, 2))
        assertEquals(2, slotIndexForPage(slots, 3))
    }

    @Test
    fun firstPageIsFirstElement() {
        assertEquals(3, SpreadSlot(listOf(3, 4)).firstPage)
    }
}
