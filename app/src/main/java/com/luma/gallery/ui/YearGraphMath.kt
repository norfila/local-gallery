package com.luma.gallery.ui

import com.luma.gallery.data.MonthStat
import com.luma.gallery.data.YearStat
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** A year of the graph. One without photos lies between others and has no [stat]. */
internal class GraphYear(val year: Int, val stat: YearStat?) {
    val count = stat?.count ?: 0
    /** Items in January to December. */
    val months = IntArray(12).also { counts -> stat?.months?.forEach { counts[it.month - 1] = it.count } }
    fun month(index: Int): MonthStat? = stat?.months?.firstOrNull { it.month == index + 1 }
}

/**
 * From the oldest to the newest year without gaps, so that the distance between two points is always a year. Unless a
 * wrong date in a file lies centuries away: then only the years with photos.
 */
internal fun graphYears(years: List<YearStat>): List<GraphYear> {
    val known = years.associateBy { it.year }
    if (known.isEmpty()) return emptyList()
    val span = known.keys.min()..known.keys.max()
    return (if (span.last - span.first > MOST_YEARS) known.keys.sorted() else span).map { GraphYear(it, known[it]) }
}

private const val MOST_YEARS = 200

/**
 * The slope at each point of a rounded line through ([x], [y]), as in Fritsch and Carlson's monotone cubic: the line goes
 * exactly through every point and between two of them never above or below both, so nothing dips below zero.
 */
internal fun curveSlopes(x: FloatArray, y: FloatArray): FloatArray {
    val last = x.size - 1
    val slopes = FloatArray(x.size)
    if (last < 1) return slopes
    val steps = FloatArray(last) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]) }
    slopes[0] = steps[0]
    slopes[last] = steps[last - 1]
    for (i in 1 until last) slopes[i] = if (steps[i - 1] * steps[i] <= 0f) 0f else (steps[i - 1] + steps[i]) / 2
    for (i in 0 until last) {
        if (steps[i] == 0f) { slopes[i] = 0f; slopes[i + 1] = 0f; continue }
        val a = slopes[i] / steps[i]
        val b = slopes[i + 1] / steps[i]
        val length = a * a + b * b
        if (length > 9f) {
            val shorter = 3f / sqrt(length)
            slopes[i] = shorter * a * steps[i]
            slopes[i + 1] = shorter * b * steps[i]
        }
    }
    return slopes
}

/** A round number a little below [most] for the one line across the graph, or null where there is none (0 or 1 item). */
internal fun roundNumberBelow(most: Int): Int? {
    if (most < 2) return null
    val size = 10.0.pow(floor(log10(most.toDouble())))
    return listOf(5.0, 2.5, 2.0, 1.0, .5).map { it * size }.firstOrNull { it <= most * .92 && it == floor(it) }?.toInt()
}

/** The point nearest to [x] of those that have photos: an empty one has nothing to show. */
internal fun nearestWithPhotos(x: Float, places: FloatArray, counts: IntArray): Int? =
    counts.indices.filter { counts[it] > 0 }.minByOrNull { abs(places[it] - x) }

/** The next point with photos after [from] in the direction of [step] (1 or -1). */
internal fun nextWithPhotos(from: Int, step: Int, counts: IntArray): Int? =
    generateSequence(from + step) { it + step }.takeWhile { it in counts.indices }.firstOrNull { counts[it] > 0 }

/**
 * Where the points are at a [zoom] from 0 (all years) to 1 (the months of year [open]). In between, the piece of the
 * line that belongs to the year grows to the full width, with its months inside.
 */
internal class GraphPlaces(count: Int, open: Int, zoom: Float, width: Float, side: Float) {
    private val room = width - 2 * side
    /** From one year to the next, with all of them in view. */
    val step = if (count > 1) room / (count - 1) else room
    val months: FloatArray
    val years: FloatArray

    init {
        fun home(index: Int) = if (count > 1) side + step * index else width / 2
        val center = home(open)
        months = FloatArray(12) { mix(center + ((it + .5f) / 12 - .5f) * step, side + room * it / 11, zoom) }
        val grown = (months[11] - months[0]) / (step * 11 / 12)
        val middle = (months[0] + months[11]) / 2
        years = FloatArray(count) { middle + (home(it) - center) * grown }
    }
}

/** The number at the top of the graph at a [zoom] between the busiest year and the busiest month. */
internal fun graphTop(year: Float, month: Float, zoom: Float): Float =
    exp(mix(ln(year.coerceAtLeast(1f)), ln(month.coerceAtLeast(1f)), zoom))

internal fun mix(from: Float, to: Float, way: Float) = from + (to - from) * way
