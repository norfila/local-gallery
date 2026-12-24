package com.luma.gallery.ui

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln

/** The fewest and the most pictures in a row. */
internal const val FewestInRow = 1
internal const val MostInRow = 6

/** How much of the way to the next number two fingers have to go for it to be taken. */
internal const val StepTaken = .4f

/** How far around that point the number stays as it is. */
private const val Tremble = .04f

/**
 * How large the pictures of a page are for each number in a row, and which number a size between two of them stands
 * for, while two fingers resize them. The page is [total] pixels wide, with [side] left free at both edges and
 * [gap] between the pictures of a row.
 */
internal class RowSizes(val total: Float, val side: Float, val gap: (Int) -> Float) {
    private val widths = FloatArray(MostInRow + 1) { count ->
        if (count == 0) 0f else ((total - 2 * side - (count - 1) * gap(count)) / count).coerceAtLeast(1f)
    }

    /** The width of a picture with [count] in a row. */
    fun width(count: Int): Float = widths[count.coerceIn(FewestInRow, MostInRow)]

    /** The number in a row a picture of [width] stands for: 3.4 is 40 % of the way from 3 to 4. */
    fun position(width: Float): Float {
        if (width >= width(FewestInRow)) return FewestInRow.toFloat()
        if (width <= width(MostInRow)) return MostInRow.toFloat()
        var count = FewestInRow
        while (width < width(count + 1)) count++
        return count + ln(width(count) / width) / ln(width(count) / width(count + 1))
    }

    /**
     * The number taken at [position] by a movement that began with [start] in a row: the next one from [StepTaken] of
     * the way on, whichever way it goes. Close to that point [current] stays, so a trembling finger does not switch
     * to and fro.
     */
    fun taken(position: Float, start: Int, current: Int): Int {
        fun at(place: Float) = (if (place >= start) floor(place + 1f - StepTaken) else ceil(place - 1f + StepTaken)).toInt()
            .coerceIn(FewestInRow, MostInRow)
        return if (current in at(position - Tremble)..at(position + Tremble)) current else at(position)
    }

    /** [width] as the fingers ask for it; beyond the first and the last number the pictures give a little and no more. */
    fun give(width: Float): Float {
        val largest = width(FewestInRow)
        val smallest = width(MostInRow)
        return when {
            width > largest -> largest * (1f + .1f * (1f - exp(-(width / largest - 1f) * 2f)))
            width < smallest -> smallest * (1f - .06f * (1f - exp(-(smallest / width.coerceAtLeast(.01f) - 1f) * 2f)))
            else -> width
        }
    }
}
