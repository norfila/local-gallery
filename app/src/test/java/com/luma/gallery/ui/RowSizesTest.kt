package com.luma.gallery.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RowSizesTest {
    private val sizes = RowSizes(total = 1080f, side = 32f) { 13f }

    @Test fun aFullRowFillsThePage() {
        for (count in 1..6) assertEquals(1080f, 2 * 32f + count * sizes.width(count) + (count - 1) * 13f, .01f)
    }

    @Test fun everyNumberStandsForItsOwnSize() {
        for (count in 1..6) assertEquals(count.toFloat(), sizes.position(sizes.width(count)), .0001f)
        val between = sizes.position((sizes.width(3) + sizes.width(4)) / 2)
        assertTrue("$between", between > 3f && between < 4f)
    }

    @Test fun aStepIsTakenFromFortyPercentOfTheWay() {
        assertEquals(3, sizes.taken(3.35f, start = 3, current = 3))
        assertEquals(4, sizes.taken(3.45f, start = 3, current = 3))
        assertEquals(3, sizes.taken(2.65f, start = 3, current = 3))
        assertEquals(2, sizes.taken(2.55f, start = 3, current = 3))
        assertEquals("Back where it began", 3, sizes.taken(3f, start = 3, current = 4))
    }

    @Test fun aNumberTakenIsNotLostAgainByATremblingFinger() {
        assertEquals(4, sizes.taken(3.38f, start = 3, current = 4))
        assertEquals(3, sizes.taken(3.42f, start = 3, current = 3))
        assertEquals(3, sizes.taken(3.3f, start = 3, current = 4))
    }

    @Test fun oneMovementCanCrossSeveralNumbers() {
        assertEquals(6, sizes.taken(6f, start = 1, current = 1))
        assertEquals(1, sizes.taken(1f, start = 6, current = 6))
    }

    @Test fun theEndsGiveALittleAndNoMore() {
        val largest = sizes.width(1)
        val smallest = sizes.width(6)
        assertTrue(sizes.give(largest * 1.2f) > largest)
        assertTrue(sizes.give(largest * 50f) <= largest * 1.1f)
        assertTrue(sizes.give(smallest * .8f) < smallest)
        assertTrue(sizes.give(.0001f) >= smallest * .94f)
        assertEquals(sizes.width(3), sizes.give(sizes.width(3)), 0f)
    }
}
