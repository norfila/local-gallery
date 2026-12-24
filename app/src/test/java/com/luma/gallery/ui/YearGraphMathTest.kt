package com.luma.gallery.ui

import com.luma.gallery.data.MonthStat
import com.luma.gallery.data.PhotoQuery
import com.luma.gallery.data.YearStat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YearGraphMathTest {
    private fun year(year: Int, vararg months: Pair<Int, Int>) =
        YearStat(year, months.sumOf { it.second }, PhotoQuery(), months.map { (month, count) -> MonthStat(month, count, PhotoQuery()) })

    @Test fun yearsRunFromOldestToNewestWithoutGaps() {
        val years = graphYears(listOf(year(2024, 3 to 7), year(2021, 1 to 2, 12 to 5)))
        assertEquals(listOf(2021, 2022, 2023, 2024), years.map { it.year })
        assertEquals(listOf(7, 0, 0, 7), years.map { it.count })
        assertArrayEquals(intArrayOf(2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 5), years[0].months)
        assertEquals(5, years[0].month(11)?.count)
        assertNull(years[0].month(5))
        assertEquals(emptyList<GraphYear>(), graphYears(emptyList()))
    }

    @Test fun aWrongDateCenturiesAwayDoesNotStretchTheGraph() =
        assertEquals(listOf(2023, 2025, 9999), graphYears(listOf(year(9999, 1 to 1), year(2025, 1 to 1), year(2023, 1 to 1))).map { it.year })

    @Test fun theLineNeverLeavesTheRangeOfItsTwoPoints() {
        listOf(floatArrayOf(0f, 0f, 900f, 0f, 0f), floatArrayOf(3f, 1000f, 990f, 1f, 0f, 500f), floatArrayOf(5f, 5f, 5f), floatArrayOf(1f, 9f), floatArrayOf(4f)).forEach { y ->
            val x = FloatArray(y.size) { it * 28f }
            val slopes = curveSlopes(x, y)
            for (i in 0 until y.lastIndex) {
                val third = 28f / 3
                val points = floatArrayOf(y[i], y[i] + slopes[i] * third, y[i + 1] - slopes[i + 1] * third, y[i + 1])
                for (step in 0..50) {
                    val t = step / 50f; val u = 1 - t
                    val at = u * u * u * points[0] + 3 * u * u * t * points[1] + 3 * u * t * t * points[2] + t * t * t * points[3]
                    assertTrue("$at between ${y[i]} and ${y[i + 1]}", at >= minOf(y[i], y[i + 1]) - .01f && at <= maxOf(y[i], y[i + 1]) + .01f)
                }
            }
        }
    }

    @Test fun theLineAcrossIsARoundNumberBelowTheHighest() {
        assertEquals(listOf(null, null, 1, 2, 5, 10, 25, 100, 2500, 5000), listOf(0, 1, 2, 3, 9, 12, 48, 180, 2_900, 7_214).map(::roundNumberBelow))
    }

    @Test fun onlyPlacesWithPhotosArePicked() {
        val places = floatArrayOf(0f, 10f, 20f, 30f)
        val counts = intArrayOf(4, 0, 0, 2)
        assertEquals(0, nearestWithPhotos(12f, places, counts))
        assertEquals(3, nearestWithPhotos(19f, places, counts))
        assertNull(nearestWithPhotos(5f, places, IntArray(4)))
        assertEquals(3, nextWithPhotos(0, 1, counts))
        assertEquals(0, nextWithPhotos(3, -1, counts))
        assertNull(nextWithPhotos(3, 1, counts))
    }

    @Test fun zoomingGrowsOneYearToTheFullWidth() {
        val far = GraphPlaces(count = 5, open = 2, zoom = 0f, width = 452f, side = 26f)
        assertArrayEquals(floatArrayOf(26f, 126f, 226f, 326f, 426f), far.years, .01f)
        // The months lie around their year, within the stretch that belongs to it.
        assertEquals(226f, (far.months.first() + far.months.last()) / 2, .01f)
        assertTrue(far.months.first() > 176f && far.months.last() < 276f)
        val close = GraphPlaces(count = 5, open = 2, zoom = 1f, width = 452f, side = 26f)
        assertEquals(26f, close.months.first(), .01f)
        assertEquals(426f, close.months.last(), .01f)
        // The neighbours have left the picture.
        assertTrue(close.years[1] < 0f && close.years[3] > 452f)
        assertEquals(226f, GraphPlaces(count = 1, open = 0, zoom = 1f, width = 452f, side = 26f).years[0], .01f)
    }
}
