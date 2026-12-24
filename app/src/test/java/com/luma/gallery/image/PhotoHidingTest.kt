package com.luma.gallery.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoHidingTest {
    private fun grey(value: Int) = (0xFF shl 24) or (value shl 16) or (value shl 8) or value

    @Test fun blurringLeavesOneColourAsItIsUpToTheEdges() {
        val pixels = IntArray(12 * 7) { 0xFF336699.toInt() }
        assertTrue(blurred(pixels, 12, 7, 3).all { it == 0xFF336699.toInt() })
    }

    @Test fun blurringTakesFineLinesAwayInBothDirections() {
        for (across in listOf(true, false)) {
            val lines = IntArray(40 * 40) { grey(if ((if (across) it % 40 else it / 40) % 2 == 0) 0 else 255) }
            val result = blurred(lines, 40, 40, 3)
            // Three rounds carry the edge's own pixels nine pixels far.
            val inside = (10 until 30).flatMap { y -> (10 until 30).map { x -> result[y * 40 + x] and 0xFF } }
            assertTrue("${inside.min()} to ${inside.max()}", inside.max() - inside.min() <= 6)
        }
    }

    @Test fun aSingleSpotSpreadsEvenlyOverItsSurroundings() {
        val spot = IntArray(31 * 31) { grey(0) }.also { it[15 * 31 + 15] = grey(255) }
        val result = blurred(spot, 31, 31, 1)
        assertEquals(result[15 * 31 + 13], result[15 * 31 + 17])
        assertEquals(result[13 * 31 + 15], result[15 * 31 + 13])
        assertEquals(grey(0), result[15 * 31 + 10])
    }
}
